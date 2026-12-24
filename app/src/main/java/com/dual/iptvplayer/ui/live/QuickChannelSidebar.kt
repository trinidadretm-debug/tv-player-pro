package com.dual.iptvplayer.ui.live

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.ChannelSearch
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun QuickChannelSidebar(
    isVisible: Boolean,
    channels: List<ChannelEntity>,
    favorites: List<ChannelEntity>,
    categories: List<CategorySummary>,
    currentChannel: ChannelEntity?,
    channelRepository: ChannelRepository,
    onChannelSelected: (ChannelEntity) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    selectedCategory: String = "ALL",
    onCategorySelected: (String) -> Unit = {}
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = slideInHorizontally { -it },
        exit = slideOutHorizontally { -it },
        modifier = modifier
    ) {
        val scope = rememberCoroutineScope()

        // Collapsible drawer state: folded by default until user presses Left
        var isCategoriesDrawerOpen by remember { mutableStateOf(false) }

        // Search query to filter channels across all categories
        var searchFilter by remember { mutableStateOf("") }

        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val searchFocusRequester = remember { FocusRequester() }
        val todosFocusRequester = remember { FocusRequester() }
        var isSearchFocused by remember { mutableStateOf(false) }

        // Context menu channel state for long-press
        var channelForContextMenu by remember { mutableStateOf<ChannelEntity?>(null) }

        // Favorite changes still being written: the star updates at once, the database follows
        var pendingFavorites by remember { mutableStateOf(emptyMap<Long, Boolean>()) }
        LaunchedEffect(favorites) {
            pendingFavorites = pendingFavorites.filter { (id, fav) -> favorites.any { it.id == id } != fav }
        }

        // Filtered channels based on selected category or global search
        val displayedChannels = remember(channels, favorites, selectedCategory, searchFilter) {
            if (searchFilter.isNotBlank()) {
                ChannelSearch.search(channels, searchFilter)
            } else {
                when (selectedCategory) {
                    "ALL" -> channels
                    "FAVORITES" -> favorites
                    else -> channels.filter { it.groupTitle.equals(selectedCategory, ignoreCase = true) }
                }
            }
        }

        val channelListState = rememberLazyListState()
        val categoryListState = rememberLazyListState()
        val firstChannelFocusRequester = remember { FocusRequester() }
        val activeChannelFocusRequester = remember { FocusRequester() }
        val targetChannelFocusRequester = remember { FocusRequester() }
        val categoryFocusRequester = remember { FocusRequester() }
        val emptyStateFocusRequester = remember { FocusRequester() }

        var lastInteractedChannelId by remember { mutableStateOf<Long?>(null) }
        var lastClosedModalChannel by remember { mutableStateOf<ChannelEntity?>(null) }

        // Choosing a category collapses the drawer, clears search, and notifies parent
        val selectCategoryAndFocusChannels: (String) -> Unit = { cat ->
            onCategorySelected(cat)
            searchFilter = ""
            isCategoriesDrawerOpen = false
            lastInteractedChannelId = null
        }

        // Search field → first result (keeps the query). The first row may carry the "active channel"
        // requester instead when it is the one playing, so both are tried after scrolling to the top.
        val focusSearchResults: () -> Unit = {
            keyboardController?.hide()
            if (displayedChannels.isNotEmpty()) {
                scope.launch {
                    channelListState.scrollToItem(0)
                    for (attempt in 1..8) {
                        delay(30)
                        val focused = runCatching { firstChannelFocusRequester.requestFocus() }.isSuccess ||
                            runCatching { activeChannelFocusRequester.requestFocus() }.isSuccess
                        if (focused) break
                    }
                }
            }
        }

        // When opened, when category changes, or when playing channel changes, center the playing channel
        LaunchedEffect(isVisible, currentChannel?.id, selectedCategory, isCategoriesDrawerOpen) {
            if (isVisible && !isCategoriesDrawerOpen && channelForContextMenu == null) {
                if (displayedChannels.isNotEmpty()) {
                    val activeIdx = displayedChannels.indexOfFirst { it.id == currentChannel?.id }
                    if (activeIdx >= 0) {
                        // Position active playing channel in the center of the list
                        val centerOffset = 4
                        channelListState.scrollToItem((activeIdx - centerOffset).coerceAtLeast(0))
                        for (attempt in 1..8) {
                            delay(40)
                            try {
                                activeChannelFocusRequester.requestFocus()
                                break
                            } catch (_: Exception) {}
                        }
                    } else {
                        channelListState.scrollToItem(0)
                        for (attempt in 1..8) {
                            delay(40)
                            try {
                                firstChannelFocusRequester.requestFocus()
                                break
                            } catch (_: Exception) {}
                        }
                    }
                } else {
                    for (attempt in 1..8) {
                        delay(40)
                        try {
                            emptyStateFocusRequester.requestFocus()
                            break
                        } catch (_: Exception) {}
                    }
                }
            } else if (isVisible && isCategoriesDrawerOpen) {
                // Focus the active category in the category drawer
                val catIdx = when (selectedCategory) {
                    "ALL" -> 0
                    "FAVORITES" -> 1
                    else -> {
                        val idx = categories.indexOfFirst { it.groupTitle.equals(selectedCategory, ignoreCase = true) }
                        if (idx >= 0) idx + 2 else 0
                    }
                }
                categoryListState.scrollToItem((catIdx - 2).coerceAtLeast(0))
                for (attempt in 1..10) {
                    delay(40)
                    try {
                        categoryFocusRequester.requestFocus()
                        break
                    } catch (_: Exception) {}
                }
            }
        }

        // When the action / favorite context menu closes, seamlessly restore focus to the channel in the list
        LaunchedEffect(channelForContextMenu) {
            if (channelForContextMenu != null) {
                lastClosedModalChannel = channelForContextMenu
                lastInteractedChannelId = channelForContextMenu?.id
            } else if (lastClosedModalChannel != null) {
                val targetId = lastClosedModalChannel?.id
                delay(50)

                val targetIdx = displayedChannels.indexOfFirst { it.id == targetId }
                val fallbackId = if (targetIdx >= 0) targetId else displayedChannels.firstOrNull()?.id
                if (fallbackId != null) {
                    lastInteractedChannelId = fallbackId
                }

                // If target index was found and is not currently visible, ensure it's in view
                if (targetIdx >= 0) {
                    val isVisibleInWindow = channelListState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
                    if (!isVisibleInWindow) {
                        channelListState.scrollToItem((targetIdx - 2).coerceAtLeast(0))
                    }
                }

                for (attempt in 1..10) {
                    delay(30)
                    try {
                        if (fallbackId != null) {
                            targetChannelFocusRequester.requestFocus()
                        } else if (displayedChannels.isNotEmpty()) {
                            firstChannelFocusRequester.requestFocus()
                        } else {
                            emptyStateFocusRequester.requestFocus()
                        }
                        break
                    } catch (_: Exception) {}
                }
                lastClosedModalChannel = null
            }
        }

        // Animated width based on drawer state: 390dp collapsed, 620dp when expanded
        val sidebarWidth by animateDpAsState(
            targetValue = if (isCategoriesDrawerOpen) 620.dp else 390.dp,
            animationSpec = tween(durationMillis = 220),
            label = "sidebarWidth"
        )

        // Master Frame: Sky blue dark glass medio transparente
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(sidebarWidth)
                .background(Color(0x82031B32)) // Azul cielo medio transparente
                .border(
                    width = 1.dp,
                    color = Color(0x3038BDF8),
                    shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
                )
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                // ==============================================================
                // Left Column: Categories Menu (~230.dp) - Desplegable / Plegable
                // ==============================================================
                AnimatedVisibility(
                    visible = isCategoriesDrawerOpen,
                    enter = expandHorizontally(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
                    exit = shrinkHorizontally(animationSpec = tween(220)) + fadeOut(animationSpec = tween(220))
                ) {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        Column(
                            modifier = Modifier
                                .width(230.dp)
                                .fillMaxHeight()
                                .background(Color(0x55021222)) // Slightly darker sky blue glass
                                .padding(vertical = 18.dp, horizontal = 12.dp)
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                        if (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                                            isCategoriesDrawerOpen = false
                                            true
                                        } else {
                                            false
                                        }
                                    } else {
                                        false
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "CATEGORÍAS",
                                    color = Color(0xFF38BDF8), // Sky blue accent
                                    fontWeight = FontWeight.Black,
                                    fontSize = 15.sp,
                                    letterSpacing = 0.5.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { isCategoriesDrawerOpen = false }
                                        .padding(4.dp)
                                    ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Cerrar categorías",
                                        tint = Color(0xFF7DD3FC),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Buscador integrado directamente en la barra de categorías (sin ventana modal)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSearchFocused) Color(0x350284C7) else Color(0x20000000))
                                    .border(
                                        width = 1.dp,
                                        color = if (isSearchFocused) Color(0xFF38BDF8) else Color(0x3038BDF8),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Buscar",
                                    tint = if (isSearchFocused || searchFilter.isNotBlank()) Color(0xFF38BDF8) else Color(0xFF7DD3FC),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchFilter.isEmpty()) {
                                        Text(
                                            text = "Buscar...",
                                            color = Color(0x80BAE6FD),
                                            fontSize = 13.sp
                                        )
                                    }
                                    BasicTextField(
                                        value = searchFilter,
                                        onValueChange = { searchFilter = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        cursorBrush = SolidColor(Color(0xFF38BDF8)),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { focusSearchResults() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(searchFocusRequester)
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
                                                        KeyEvent.KEYCODE_DPAD_RIGHT,
                                                        KeyEvent.KEYCODE_ENTER,
                                                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                                            focusSearchResults()
                                                            true
                                                        }
                                                        KeyEvent.KEYCODE_DPAD_DOWN,
                                                        KeyEvent.KEYCODE_BACK,
                                                        KeyEvent.KEYCODE_ESCAPE -> {
                                                            keyboardController?.hide()
                                                            try {
                                                                todosFocusRequester.requestFocus()
                                                            } catch (_: Exception) {}
                                                            true
                                                        }
                                                        else -> false
                                                    }
                                                } else false
                                            }
                                    )
                                }
                                if (searchFilter.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                searchFilter = ""
                                                keyboardController?.hide()
                                                focusManager.clearFocus()
                                                try {
                                                    todosFocusRequester.requestFocus()
                                                } catch (_: Exception) {}
                                            }
                                            .padding(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Limpiar",
                                            tint = Color(0xFFBAE6FD),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            LazyColumn(
                                state = categoryListState,
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // 0. "TODOS" option
                                item {
                                    val isChosen = selectedCategory == "ALL" && searchFilter.isBlank()
                                    val cardModifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(todosFocusRequester)
                                        .then(if (isChosen) Modifier.focusRequester(categoryFocusRequester) else Modifier)
                                        .onPreviewKeyEvent { keyEvent ->
                                            if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                                when (keyEvent.nativeKeyEvent.keyCode) {
                                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                                        searchFocusRequester.requestFocus()
                                                        true
                                                    }
                                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                        // With an active search, jump to its results instead of wiping it
                                                        if (searchFilter.isNotBlank()) focusSearchResults()
                                                        else selectCategoryAndFocusChannels("ALL")
                                                        true
                                                    }
                                                    else -> false
                                                }
                                            } else {
                                                false
                                            }
                                        }
                                    TvFocusableCard(
                                        onClick = { selectCategoryAndFocusChannels("ALL") },
                                        modifier = cardModifier,
                                        unfocusedBackground = if (isChosen) Color(0x280284C7) else Color.Transparent,
                                        focusedBackground = Color(0x800284C7),
                                        unfocusedBorder = Color.Transparent,
                                        focusedBorder = Color.Transparent,
                                        unfocusedElevation = 0.dp,
                                        focusedElevation = 0.dp,
                                        scaleOnFocus = 1.0f,
                                        shape = RoundedCornerShape(6.dp)
                                    ) { isFocused ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "📺 Todos",
                                                color = if (isChosen || isFocused) Color.White else Color(0xFFBAE6FD),
                                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 13.sp
                                            )
                                            Text(
                                                text = "${channels.size}",
                                                color = Color(0xFF7DD3FC),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }

                                // 2. "FAVORITOS" option (siempre justo debajo de Todos)
                                item {
                                    val isChosen = selectedCategory == "FAVORITES"
                                    val cardModifier = (if (isChosen) {
                                        Modifier.fillMaxWidth().focusRequester(categoryFocusRequester)
                                    } else {
                                        Modifier.fillMaxWidth()
                                    }).onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                            keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                                        ) {
                                            selectCategoryAndFocusChannels("FAVORITES")
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    TvFocusableCard(
                                        onClick = { selectCategoryAndFocusChannels("FAVORITES") },
                                        modifier = cardModifier,
                                        unfocusedBackground = if (isChosen) Color(0x280284C7) else Color.Transparent,
                                        focusedBackground = Color(0x800284C7),
                                        unfocusedBorder = Color.Transparent,
                                        focusedBorder = Color.Transparent,
                                        unfocusedElevation = 0.dp,
                                        focusedElevation = 0.dp,
                                        scaleOnFocus = 1.0f,
                                        shape = RoundedCornerShape(6.dp)
                                    ) { isFocused ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.Star,
                                                    contentDescription = null,
                                                    tint = TvCyanAccent,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Favoritos",
                                                    color = if (isChosen || isFocused) Color.White else Color(0xFFBAE6FD),
                                                    fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 13.sp
                                                )
                                            }
                                            Text(
                                                text = "${favorites.size}",
                                                color = Color(0xFF7DD3FC),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }

                                // 3. Dynamic Categories from playlist (debajo de Favoritos)
                                items(categories, key = { it.groupTitle }) { cat ->
                                    val isChosen = selectedCategory == cat.groupTitle
                                    val cardModifier = (if (isChosen) {
                                        Modifier.fillMaxWidth().focusRequester(categoryFocusRequester)
                                    } else {
                                        Modifier.fillMaxWidth()
                                    }).onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                            keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                                        ) {
                                            selectCategoryAndFocusChannels(cat.groupTitle)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    TvFocusableCard(
                                        onClick = { selectCategoryAndFocusChannels(cat.groupTitle) },
                                        modifier = cardModifier,
                                        unfocusedBackground = if (isChosen) Color(0x280284C7) else Color.Transparent,
                                        focusedBackground = Color(0x800284C7),
                                        unfocusedBorder = Color.Transparent,
                                        focusedBorder = Color.Transparent,
                                        unfocusedElevation = 0.dp,
                                        focusedElevation = 0.dp,
                                        scaleOnFocus = 1.0f,
                                        shape = RoundedCornerShape(6.dp)
                                    ) { isFocused ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = cat.groupTitle,
                                                color = if (isChosen) Color(0xFF38BDF8) else if (isFocused) Color.White else Color(0xFFE2E8F0),
                                                fontWeight = if (isChosen || isFocused) FontWeight.Bold else FontWeight.Normal,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "${cat.channelCount}",
                                                color = if (isChosen) Color(0xFF38BDF8) else Color(0xFF7DD3FC),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Vertical Divider between panels
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(Color(0x2538BDF8))
                        )
                    }
                }

                // ==========================================
                // Right Column: Channel List (~390.dp)
                // ==========================================
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(vertical = 18.dp, horizontal = 14.dp)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                if (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                    // Expand categories drawer on DPAD_LEFT
                                    isCategoriesDrawerOpen = true
                                    true
                                } else if (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                                    if (isCategoriesDrawerOpen) {
                                        isCategoriesDrawerOpen = false
                                        true
                                    } else {
                                        onClose()
                                        true
                                    }
                                } else {
                                    false
                                }
                            } else {
                                false
                            }
                        }
                ) {
                    // Header of current category with touch indicator to open categories
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    isCategoriesDrawerOpen = !isCategoriesDrawerOpen
                                    if (isCategoriesDrawerOpen) {
                                        scope.launch {
                                            delay(100)
                                            try {
                                                categoryFocusRequester.requestFocus()
                                            } catch (_: Exception) {}
                                        }
                                    }
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                        ) {
                            // Touch & TV Hint chip: "◄ Categorías" toggles drawer on click or Left D-pad
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isCategoriesDrawerOpen) Color(0xFF0284C7) else Color(0x3038BDF8))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (isCategoriesDrawerOpen) "▲ Ocultar" else "◄ Categorías",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(
                                text = if (searchFilter.isNotBlank()) "Búsqueda: $searchFilter" else when (selectedCategory) {
                                    "ALL" -> "TODOS"
                                    "FAVORITES" -> "FAVORITOS"
                                    else -> selectedCategory
                                },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = "${displayedChannels.size} canales",
                            color = Color(0xFFBAE6FD),
                            fontSize = 12.sp
                        )
                    }


                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "💡 Mantén presionado OK para Favorito",
                            color = Color(0xFF7DD3FC),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (displayedChannels.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (selectedCategory == "FAVORITES") "No hay canales favoritos aún" else "No hay canales en esta categoría",
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                TvFocusableCard(
                                    onClick = {
                                        selectCategoryAndFocusChannels("ALL")
                                    },
                                    modifier = Modifier.focusRequester(emptyStateFocusRequester),
                                    shape = RoundedCornerShape(10.dp),
                                    unfocusedBackground = Color(0x300284C7),
                                    focusedBackground = Color(0xFF0284C7)
                                ) { isFocused ->
                                    Text(
                                        text = "Ver Todos los Canales",
                                        color = if (isFocused) Color.White else Color(0xFFBAE6FD),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        val favoriteIds = remember(favorites, pendingFavorites) {
                            favorites.mapTo(HashSet()) { it.id }.apply {
                                pendingFavorites.forEach { (id, fav) -> if (fav) add(id) else remove(id) }
                            }
                        }

                        LazyColumn(
                            state = channelListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            itemsIndexed(displayedChannels, key = { _, ch -> ch.id }) { index, ch ->
                                val isTarget = (ch.id == lastInteractedChannelId)
                                val isSelected = currentChannel?.id == ch.id
                                val isFav = favoriteIds.contains(ch.id)
                                val isFirst = (index == 0)

                                val cardModifier = when {
                                    isTarget -> Modifier.fillMaxWidth().focusRequester(targetChannelFocusRequester)
                                    isSelected -> Modifier.fillMaxWidth().focusRequester(activeChannelFocusRequester)
                                    isFirst -> Modifier.fillMaxWidth().focusRequester(firstChannelFocusRequester)
                                    else -> Modifier.fillMaxWidth()
                                }

                                TvFocusableCard(
                                    onClick = {
                                        lastInteractedChannelId = ch.id
                                        onChannelSelected(ch)
                                    },
                                    onLongClick = {
                                        lastInteractedChannelId = ch.id
                                        channelForContextMenu = ch
                                    },
                                    modifier = cardModifier,
                                    unfocusedBackground = if (isSelected) Color(0x250284C7) else Color.Transparent,
                                    focusedBackground = Color(0x800284C7),
                                    unfocusedBorder = Color.Transparent,
                                    focusedBorder = Color.Transparent,
                                    unfocusedElevation = 0.dp,
                                    focusedElevation = 0.dp,
                                    scaleOnFocus = 1.0f,
                                    shape = RoundedCornerShape(6.dp)
                                ) { isFocused ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Channel Number
                                        Text(
                                            text = ch.channelNumber.toString().padStart(3, '0'),
                                            color = if (isFocused || isSelected) Color(0xFF38BDF8) else Color(0xFFBAE6FD),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.width(34.dp)
                                        )

                                        Spacer(modifier = Modifier.width(4.dp))

                                        // Logo with transparent background
                                        ChannelLogoImage(
                                            logoUrl = ch.logoUrl,
                                            channelName = ch.name,
                                            size = 36.dp,
                                            cornerRadius = 6.dp
                                        )

                                        Spacer(modifier = Modifier.width(10.dp))

                                        // Name & Category
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = ch.name,
                                                color = Color.White,
                                                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = ch.groupTitle,
                                                color = Color(0xFFBAE6FD),
                                                fontSize = 11.sp
                                            )
                                        }

                                        // Favorite Golden Star Indicator
                                        if (isFav) {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = "Favorito",
                                                tint = Color(0xFFFBBF24), // Golden star
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                        }

                                        // Live Indicator
                                        if (isSelected) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(TvStatusLive)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "VIVO",
                                                    color = Color.White,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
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

            // Modal / Menú Contextual para Favoritos y Acciones del Canal
            val targetCh = channelForContextMenu
            if (targetCh != null) {
                val isTargetFav = pendingFavorites[targetCh.id] ?: favorites.any { it.id == targetCh.id }
                val favFocusRequester = remember { FocusRequester() }
                var dialogOpenedAt by remember(targetCh.id) { mutableLongStateOf(System.currentTimeMillis()) }
                // The OK held down to open this menu must not press its buttons: wait for a new press
                var waitingForNewPress by remember(targetCh.id) { mutableStateOf(true) }

                LaunchedEffect(targetCh.id) {
                    dialogOpenedAt = System.currentTimeMillis()
                    delay(50)
                    try {
                        favFocusRequester.requestFocus()
                    } catch (_: Exception) {}
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xCC000000))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (System.currentTimeMillis() - dialogOpenedAt > 250L) {
                                    lastInteractedChannelId = targetCh.id
                                    lastClosedModalChannel = targetCh
                                    channelForContextMenu = null
                                }
                            }
                        )
                        .onPreviewKeyEvent { keyEvent ->
                            val native = keyEvent.nativeKeyEvent
                            val isCenterKey = native.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                                native.keyCode == KeyEvent.KEYCODE_ENTER ||
                                native.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                            if (isCenterKey && waitingForNewPress) {
                                if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) {
                                    waitingForNewPress = false
                                    false
                                } else {
                                    true
                                }
                            } else if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK
                            ) {
                                lastInteractedChannelId = targetCh.id
                                lastClosedModalChannel = targetCh
                                channelForContextMenu = null
                                true
                            } else {
                                false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(330.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xF5041C33))
                            .border(1.5.dp, Color(0x9038BDF8), RoundedCornerShape(16.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                            .padding(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Header: Logo & Canal
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ChannelLogoImage(
                                    logoUrl = targetCh.logoUrl,
                                    channelName = targetCh.name,
                                    size = 44.dp,
                                    cornerRadius = 8.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = targetCh.name,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = targetCh.groupTitle,
                                        color = Color(0xFFBAE6FD),
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            // Botón 1: ⭐ Agregar a Favoritos / Quitar de Favoritos
                            TvFocusableCard(
                                onClick = {
                                    lastInteractedChannelId = targetCh.id
                                    lastClosedModalChannel = targetCh
                                    pendingFavorites = pendingFavorites + (targetCh.id to !isTargetFav)
                                    channelRepository.toggleFavoriteInBackground(targetCh.id)
                                    channelForContextMenu = null
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(favFocusRequester),
                                unfocusedBackground = if (isTargetFav) Color(0x35F59E0B) else Color(0x250284C7),
                                focusedBackground = if (isTargetFav) Color(0xD0D97706) else Color(0xD00284C7),
                                focusedBorder = if (isTargetFav) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                                shape = RoundedCornerShape(10.dp)
                            ) { isFocused ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = if (isTargetFav) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (isTargetFav) "Quitar de Favoritos" else "Agregar a Favoritos",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Botón 2: ▶ Reproducir Canal
                            TvFocusableCard(
                                onClick = {
                                    lastInteractedChannelId = targetCh.id
                                    lastClosedModalChannel = targetCh
                                    onChannelSelected(targetCh)
                                    channelForContextMenu = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                                unfocusedBackground = Color(0x20000000),
                                focusedBackground = Color(0xD00284C7),
                                focusedBorder = Color(0xFF38BDF8),
                                shape = RoundedCornerShape(10.dp)
                            ) { isFocused ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Reproducir Canal",
                                        color = Color.White,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Botón 3: Cancelar / Cerrar
                            TvFocusableCard(
                                onClick = {
                                    lastInteractedChannelId = targetCh.id
                                    lastClosedModalChannel = targetCh
                                    channelForContextMenu = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                                unfocusedBackground = Color.Transparent,
                                focusedBackground = Color(0x40FFFFFF),
                                focusedBorder = Color(0x80FFFFFF),
                                shape = RoundedCornerShape(10.dp)
                            ) { isFocused ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Cancelar",
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 13.sp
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

