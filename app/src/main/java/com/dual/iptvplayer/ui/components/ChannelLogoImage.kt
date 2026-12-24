package com.dual.iptvplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.dual.iptvplayer.ui.theme.TvBlueAccent
import com.dual.iptvplayer.ui.theme.TvCyanAccent
import com.dual.iptvplayer.ui.theme.TvSurfaceElevated

@Composable
fun ChannelLogoImage(
    logoUrl: String?,
    channelName: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    cornerRadius: Dp = 8.dp
) {
    val shape = RoundedCornerShape(cornerRadius)

    if (logoUrl.isNullOrBlank()) {
        PlaceholderLogo(modifier = modifier.size(size), shape = shape)
    } else {
        var isError by remember(logoUrl) { mutableStateOf(false) }

        if (isError) {
            PlaceholderLogo(modifier = modifier.size(size), shape = shape)
        } else {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(logoUrl)
                    .crossfade(true)
                    .allowHardware(true)
                    .build(),
                contentDescription = channelName,
                contentScale = ContentScale.Fit,
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color.Transparent),
                onError = { isError = true }
            )
        }
    }
}

@Composable
private fun PlaceholderLogo(
    modifier: Modifier,
    shape: RoundedCornerShape
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color.Transparent)
            .border(1.dp, Color(0x22FFFFFF), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Tv,
            contentDescription = null,
            tint = TvCyanAccent.copy(alpha = 0.7f),
            modifier = Modifier.size(22.dp)
        )
    }
}
