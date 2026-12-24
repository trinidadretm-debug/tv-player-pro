package com.dual.iptvplayer.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.BuildConfig
import com.dual.iptvplayer.ui.components.GlassSurface
import com.dual.iptvplayer.ui.theme.*

enum class NavDestination(val title: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Default.Home),
    LIVE_TV("TV en Vivo", Icons.Default.Tv),
    FAVORITES("Favoritos", Icons.Default.Star),
    RECENTS("Recientes", Icons.Default.History),
    EPG("Guía TV / EPG", Icons.Default.ViewTimeline),
    PLAYLISTS("Mis Listas IPTV", Icons.AutoMirrored.Filled.PlaylistPlay),
    VOD("Películas y Series", Icons.Default.Movie),
    CATEGORIES("Categorías", Icons.Default.Category),
    SEARCH("Buscar", Icons.Default.Search),
    SETTINGS("Configuración", Icons.Default.Settings)
}

@Composable
fun TvSideNavigationRail(
    currentDestination: NavDestination,
    onDestinationSelected: (NavDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    var isRailFocused by remember { mutableStateOf(false) }
    val selectedItemFocusRequester = remember { FocusRequester() }

    // The remote needs something focused as soon as the menu opens
    LaunchedEffect(Unit) {
        runCatching { selectedItemFocusRequester.requestFocus() }
    }

    val railWidth by animateDpAsState(
        targetValue = if (isRailFocused) 230.dp else 80.dp,
        animationSpec = tween(durationMillis = 200),
        label = "railWidth"
    )

    GlassSurface(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight(),
        shape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        backgroundColor = TvGlassDark.copy(alpha = 0.95f),
        borderColor = TvBorderNormal
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { isRailFocused = it.hasFocus }
                .padding(vertical = 14.dp, horizontal = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // App Logo / Title
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvBlueAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = "Logo",
                        tint = TvCyanAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }

                if (isRailFocused) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "TV PLAYER PRO",
                        color = TvCyanAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 1.sp
                    )
                }
            }

            // Navigation Items
            // Scrolls: on a 540 dp high TV the last items did not fit
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                NavDestination.entries.forEach { destination ->
                    val isSelected = currentDestination == destination

                    RailItem(
                        destination = destination,
                        isSelected = isSelected,
                        isExpanded = isRailFocused,
                        modifier = if (isSelected) Modifier.focusRequester(selectedItemFocusRequester) else Modifier,
                        onClick = { onDestinationSelected(destination) }
                    )
                }
            }

            // Footer info
            if (isRailFocused) {
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    color = TvTextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

@Composable
private fun RailItem(
    destination: NavDestination,
    isSelected: Boolean,
    isExpanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused -> TvCyanAccent
            isSelected -> TvBlueAccent.copy(alpha = 0.35f)
            else -> Color.Transparent
        },
        label = "railItemBg"
    )

    val contentColor = when {
        isFocused -> TvBackgroundDark
        isSelected -> TvCyanAccent
        else -> TvTextSecondary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(
                width = if (isFocused) 2.dp else if (isSelected) 1.dp else 0.dp,
                color = if (isFocused) TvBorderFocused else if (isSelected) TvBorderNormal else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 9.dp, horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = destination.title,
            tint = contentColor,
            modifier = Modifier.size(24.dp)
        )

        if (isExpanded) {
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = destination.title,
                color = contentColor,
                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1
            )
        }
    }
}
