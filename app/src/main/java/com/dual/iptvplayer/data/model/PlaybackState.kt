package com.dual.iptvplayer.data.model

import com.dual.iptvplayer.data.preferences.ProgramReminder

enum class PlayerStatus {
    IDLE,
    CONNECTING,
    BUFFERING,
    PLAYING,
    PAUSED,
    ERROR
}

enum class AspectRatioMode(val label: String) {
    FIT("Ajustar"),
    ZOOM("Zoom"),
    FILL("Llenar"),
    SIXTEEN_NINE("16:9"),
    FOUR_THREE("4:3")
}

/** An audio or subtitle track of the stream; [group] and [track] locate it inside the player */
data class TrackOption(val label: String, val group: Int, val track: Int, val isSelected: Boolean)

/** A movie or episode; [key] identifies it to remember where it was left */
data class VodItem(val key: String, val title: String, val subtitle: String, val url: String, val posterUrl: String? = null)

data class PlayerUiState(
    val status: PlayerStatus = PlayerStatus.IDLE,
    val currentChannel: ChannelEntity? = null,
    val currentProgram: EpgProgramEntity? = null,
    val nextProgram: EpgProgramEntity? = null,
    val isFavorite: Boolean = false,
    val isMuted: Boolean = false,
    val volume: Float = 1.0f,
    val aspectRatio: AspectRatioMode = AspectRatioMode.FIT,
    val isOsdVisible: Boolean = false,
    val isQuickChannelListVisible: Boolean = false,
    val isQuickEpgVisible: Boolean = false,
    val isPlaylistManagerVisible: Boolean = false,
    val is4to3: Boolean = false,
    val videoHeight: Int = 0, // 0 = not known yet
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val sourceNumber: Int = 1, // which address of the channel is playing
    val sourceCount: Int = 1,
    val vod: VodItem? = null, // a movie or episode is playing instead of a channel
    val playbackPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isOptionsVisible: Boolean = false,
    val audioTracks: List<TrackOption> = emptyList(),
    val textTracks: List<TrackOption> = emptyList(),
    val typedNumber: String = "", // channel number being typed with the remote
    val notice: String? = null, // short message on screen
    val sleepMinutes: Int = 0, // 0 = off
    val isSleepWarningVisible: Boolean = false,
    val isSleepDue: Boolean = false,
    val reminder: ProgramReminder? = null, // the program about to start
    val selectedCategory: String = "ALL"
)
