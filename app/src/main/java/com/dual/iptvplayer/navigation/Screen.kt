package com.dual.iptvplayer.navigation

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Dashboard : Screen("dashboard")
    object Vod : Screen("vod")
    object LiveTv : Screen("live_tv")
}
