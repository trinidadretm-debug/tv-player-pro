package com.dual.iptvplayer.ui.live

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.dual.iptvplayer.data.model.AspectRatioMode
import com.dual.iptvplayer.player.ExoPlayerManager

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerSurface(
    exoPlayerManager: ExoPlayerManager,
    aspectRatioMode: AspectRatioMode,
    modifier: Modifier = Modifier,
    is4to3: Boolean = false
) {
    val targetResizeMode = when (aspectRatioMode) {
        AspectRatioMode.FIT -> {
            // Auto adapt 4:3 channels to full screen without exceeding screen box and without cropping!
            if (is4to3) AspectRatioFrameLayout.RESIZE_MODE_FILL else AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        // Forced ratios: the picture fills a box of that shape
        AspectRatioMode.SIXTEEN_NINE,
        AspectRatioMode.FOUR_THREE,
        AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }
    val pictureModifier = when (aspectRatioMode) {
        AspectRatioMode.SIXTEEN_NINE -> Modifier.aspectRatio(16f / 9f)
        AspectRatioMode.FOUR_THREE -> Modifier.aspectRatio(4f / 3f, matchHeightConstraintsFirst = true)
        else -> Modifier.fillMaxSize()
    }

    // Read here so a rebuilt player (buffer / decoder settings) re-runs `update` and rebinds the view
    val playerGeneration by exoPlayerManager.playerGeneration.collectAsState()

    Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            modifier = pictureModifier,
            factory = { context ->
                PlayerView(context).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    useController = false // Custom OSD controls used instead
                    player = exoPlayerManager.getPlayer()
                    resizeMode = targetResizeMode
                    isClickable = false
                }
            },
            update = { playerView ->
                playerGeneration.let { playerView.player = exoPlayerManager.getPlayer() }
                playerView.resizeMode = targetResizeMode
            },
            onRelease = { it.player = null }
        )
    }
}
