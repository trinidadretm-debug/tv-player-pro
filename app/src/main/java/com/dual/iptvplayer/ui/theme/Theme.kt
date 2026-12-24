package com.dual.iptvplayer.ui.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

@OptIn(ExperimentalTvMaterial3Api::class)
private val TvColorScheme = darkColorScheme(
    primary = TvCyanAccent,
    onPrimary = TvBackgroundDark,
    primaryContainer = TvBlueAccent,
    onPrimaryContainer = TvTextPrimary,
    secondary = TvBlueAccent,
    onSecondary = TvTextPrimary,
    background = TvBackgroundDark,
    onBackground = TvTextPrimary,
    surface = TvSurfaceDark,
    onSurface = TvTextPrimary,
    surfaceVariant = TvSurfaceElevated,
    onSurfaceVariant = TvTextSecondary,
    border = TvBorderNormal
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DualIPTVPlayerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TvColorScheme,
        typography = TvTypography,
        content = content
    )
}
