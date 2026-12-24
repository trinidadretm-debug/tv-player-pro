package com.dual.iptvplayer.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlayerStatus
import com.dual.iptvplayer.data.model.TrackOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class ExoPlayerManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(12, 5, TimeUnit.MINUTES))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private var exoPlayer: ExoPlayer? = null

    var onStatusChanged: ((PlayerStatus) -> Unit)? = null
    var onError: ((message: String, isRecoverable: Boolean) -> Unit)? = null
    var onVideoSizeDetected: ((is4to3: Boolean, height: Int) -> Unit)? = null

    var onTracksChanged: ((audio: List<TrackOption>, text: List<TrackOption>) -> Unit)? = null
    var onVodEnded: (() -> Unit)? = null

    var isStream4to3: Boolean = false
        private set

    private var currentChannel: ChannelEntity? = null
    private var isMuted: Boolean = false
    private var isVod: Boolean = false
    private var startPositionMs: Long = 0L

    // The address has no ".m3u8" but turned out to be an HLS playlist
    private var treatAsHls: Boolean = false

    fun getPlayer(): ExoPlayer {
        if (exoPlayer == null) {
            initPlayer()
        }
        return exoPlayer!!
    }

    // Settings "Perfil de Buffer" / "Modo de Decodificación" labels the current player was built with
    private var bufferProfile: String = ""
    private var decoderMode: String = ""

    private val _playerGeneration = MutableStateFlow(0)
    /** Bumped every time the ExoPlayer instance is (re)created so the PlayerView rebinds to it */
    val playerGeneration: StateFlow<Int> = _playerGeneration.asStateFlow()

    /** Applies buffer / decoder settings; an existing player is rebuilt and resumes the current channel */
    fun applyPlaybackSettings(bufferProfile: String, decoderMode: String) {
        if (bufferProfile == this.bufferProfile && decoderMode == this.decoderMode) return
        this.bufferProfile = bufferProfile
        this.decoderMode = decoderMode

        val player = exoPlayer ?: return // Applied when the player is first created
        val shouldResume = currentChannel != null && player.mediaItemCount > 0
        player.release()
        exoPlayer = null
        initPlayer()
        if (shouldResume) {
            retry()
        }
    }

    private fun buildCodecSelector(): MediaCodecSelector {
        // Stable sort: decoders of the preferred kind first, the rest kept as fallback
        val preferHardware = when {
            decoderMode.startsWith("Software") -> false
            decoderMode.startsWith("Hardware") -> true
            else -> return MediaCodecSelector.DEFAULT // "Automático": platform order
        }
        return MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            MediaCodecSelector.DEFAULT
                .getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                .sortedBy { if (preferHardware) !it.hardwareAccelerated else it.hardwareAccelerated }
        }
    }

    private fun initPlayer() {
        // Optimized live streaming load control: min / max / buffer-for-playback / rebuffer (ms)
        val (minMs, maxMs, playbackMs, rebufferMs) = when {
            bufferProfile.startsWith("Rápido") -> listOf(5_000, 20_000, 1_000, 2_000)
            bufferProfile.startsWith("Extendido") -> listOf(30_000, 120_000, 2_000, 4_000)
            else -> listOf(15_000, 50_000, 1_000, 2_000) // Estándar
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minMs, maxMs, playbackMs, rebufferMs)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setPreferredTextLanguage("es"))
        }

        // Decoder order follows the "Modo de Decodificación" setting; fallback keeps playback alive.
        // EXTENSION_RENDERER_MODE_ON adds the FFmpeg audio renderer (media3-ffmpeg-decoder) after the
        // platform ones: it decodes MP2 / AC-3 / E-AC-3 audio that most TV boxes have no decoder for.
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setMediaCodecSelector(buildCodecSelector())
            .setEnableDecoderFallback(true)

        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        exoPlayer = ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(audioAttributes, true)
            .build().apply {
                playWhenReady = true
                volume = if (isMuted) 0f else 1f
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_IDLE -> onStatusChanged?.invoke(PlayerStatus.IDLE)
                            Player.STATE_BUFFERING -> onStatusChanged?.invoke(PlayerStatus.BUFFERING)
                            Player.STATE_READY -> {
                                if (playWhenReady) {
                                    onStatusChanged?.invoke(PlayerStatus.PLAYING)
                                } else {
                                    onStatusChanged?.invoke(PlayerStatus.PAUSED)
                                }
                            }
                            // A live channel never ends on its own: the server cut it, so reconnect
                            Player.STATE_ENDED ->
                                if (isVod) onVodEnded?.invoke() else onError?.invoke("La emisión se ha interrumpido", true)
                        }
                    }

                    override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            val pixelRatio = if (videoSize.pixelWidthHeightRatio > 0f) videoSize.pixelWidthHeightRatio else 1.0f
                            val calculatedRatio = (videoSize.width.toFloat() / videoSize.height.toFloat()) * pixelRatio
                            // Classic 4:3 is ~1.33. Ratio between 1.10 and 1.50 indicates 4:3 SD content
                            val is43 = calculatedRatio in 1.10f..1.50f
                            isStream4to3 = is43
                            onVideoSizeDetected?.invoke(is43, videoSize.height)
                        }
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        onTracksChanged?.invoke(optionsOf(tracks, C.TRACK_TYPE_AUDIO), optionsOf(tracks, C.TRACK_TYPE_TEXT))
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) {
                            onStatusChanged?.invoke(PlayerStatus.PLAYING)
                        } else if (playbackState == Player.STATE_READY) {
                            onStatusChanged?.invoke(PlayerStatus.PAUSED)
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        // Live HLS window moved past us (common after a stall): jump back to the live edge
                        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                            seekToDefaultPosition()
                            prepare()
                            return
                        }
                        // Not a media file: some servers hand out HLS playlists under any address
                        val channel = currentChannel
                        if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
                            channel != null && !treatAsHls && !isHlsUrl(channel.streamUrl)
                        ) {
                            treatAsHls = true
                            startStream(channel)
                            return
                        }
                        val isRecoverable = error.errorCode in 2000..2999 // ERROR_CODE_IO_* (network / HTTP)
                        val message = when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                                "Error de conexión con el servidor del stream"
                            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                                val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                                "El canal está fuera de línea o no permite el acceso" + (code?.let { " (HTTP $it)" } ?: "")
                            }
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                                "Formato de stream no compatible o corrupto"
                            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                                "Fallo en el decodificador de vídeo"
                            else -> "No se puede reproducir este canal (${error.errorCodeName})"
                        }
                        onError?.invoke(message, isRecoverable)
                    }
                })
            }
        _playerGeneration.value++
    }

    fun playChannel(channel: ChannelEntity) {
        isVod = false
        startPositionMs = 0L
        treatAsHls = false
        startStream(channel)
    }

    /** A movie or episode: it can be paused and moved, and ends */
    fun playVod(url: String, positionMs: Long) {
        isVod = true
        startPositionMs = positionMs
        treatAsHls = false
        startStream(ChannelEntity(playlistId = 0, streamUrl = url, name = ""))
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val end = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        player.seekTo(positionMs.coerceIn(0L, end))
    }

    val positionMs: Long get() = exoPlayer?.currentPosition ?: 0L
    val durationMs: Long get() = exoPlayer?.duration?.takeIf { it != C.TIME_UNSET } ?: 0L

    private fun optionsOf(tracks: Tracks, type: Int): List<TrackOption> =
        tracks.groups.withIndex().filter { it.value.type == type }.flatMapIndexed { position, (groupIndex, group) ->
            (0 until group.length).filter { group.isTrackSupported(it) }.map { trackIndex ->
                val format = group.getTrackFormat(trackIndex)
                val language = format.language?.takeIf { it != C.LANGUAGE_UNDETERMINED }
                    ?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale("es")) }
                    ?.replaceFirstChar { it.uppercase() }
                TrackOption(
                    label = listOfNotNull(language, format.label?.takeIf { it.isNotBlank() && !it.equals(language, true) })
                        .joinToString(" · ").ifEmpty { "Pista ${trackIndex + 1 + position}" },
                    group = groupIndex,
                    track = trackIndex,
                    isSelected = group.isTrackSelected(trackIndex)
                )
            }
        }

    /** null turns the subtitles off */
    fun selectText(option: TrackOption?) = select(C.TRACK_TYPE_TEXT, option)

    fun selectAudio(option: TrackOption) = select(C.TRACK_TYPE_AUDIO, option)

    private fun select(type: Int, option: TrackOption?) {
        val player = exoPlayer ?: return
        val group = option?.let { player.currentTracks.groups.getOrNull(it.group) }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, option == null)
            .apply { if (group != null) addOverride(TrackSelectionOverride(group.mediaTrackGroup, option.track)) }
            .build()
    }

    private fun startStream(channel: ChannelEntity) {
        currentChannel = channel
        val player = getPlayer()

        // Cleanly stop any existing stream and discard all media items & buffers immediately
        player.playWhenReady = false
        player.stop()
        player.clearMediaItems()

        onStatusChanged?.invoke(PlayerStatus.CONNECTING)

        val userAgent = channel.userAgent?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT
        val httpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(userAgent)

        val headers = mutableMapOf<String, String>()
        if (!channel.httpReferrer.isNullOrBlank()) {
            headers["Referer"] = channel.httpReferrer!!
            try {
                val refUri = Uri.parse(channel.httpReferrer)
                if (!refUri.scheme.isNullOrBlank() && !refUri.host.isNullOrBlank()) {
                    headers["Origin"] = "${refUri.scheme}://${refUri.host}"
                }
            } catch (_: Exception) {}
        }
        if (headers.isNotEmpty()) {
            httpDataSourceFactory.setDefaultRequestProperties(headers)
        }

        val mediaSource = createMediaSource(channel.streamUrl, httpDataSourceFactory)
        if (startPositionMs > 0) player.setMediaSource(mediaSource, startPositionMs) else player.setMediaSource(mediaSource)
        player.prepare()
        player.playWhenReady = true
    }

    fun stop() {
        exoPlayer?.let { player ->
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
        }
    }

    private fun createMediaSource(
        streamUrl: String,
        dataSourceFactory: OkHttpDataSource.Factory
    ): MediaSource {
        val uri = Uri.parse(streamUrl)
        val mediaItem = MediaItem.fromUri(uri)

        // If URL points to HLS (.m3u8), explicitly create HlsMediaSource
        return if (treatAsHls || isHlsUrl(streamUrl)) {
            // No chunkless preparation: many IPTV servers (e.g. Flussonic) declare CODECS="avc1..." only,
            // hiding the muxed MP2/AC-3 audio; reading the first segment exposes the real tracks.
            HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(false)
                .setExtractorFactory(DefaultHlsExtractorFactory(IPTV_TS_FLAGS, /* exposeCea608WhenMissingDeclarations= */ true))
                .createMediaSource(mediaItem)
        } else {
            DefaultMediaSourceFactory(context, DefaultExtractorsFactory().setTsExtractorFlags(IPTV_TS_FLAGS))
                .setDataSourceFactory(dataSourceFactory)
                .createMediaSource(mediaItem)
        }
    }

    private fun isHlsUrl(url: String): Boolean = url.contains(".m3u8", ignoreCase = true)

    companion object {
        const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Linux; Android TV) AppleWebKit/537.36 ExoPlayer/Media3"
        /**
         * Satellite re-streams often carry H.264 without IDR frames (open GOP, I-slices only) or without
         * access unit delimiters: by default no keyframe is ever found and playback buffers forever.
         */
        private const val IPTV_TS_FLAGS =
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
    }

    fun play() {
        exoPlayer?.play()
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun togglePlayPause() {
        exoPlayer?.let {
            if (it.isPlaying) it.pause() else it.play()
        }
    }

    fun toggleMute(): Boolean {
        isMuted = !isMuted
        exoPlayer?.volume = if (isMuted) 0f else 1f
        return isMuted
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        exoPlayer?.volume = clamped
        isMuted = clamped == 0f
    }

    fun retry() {
        val channel = currentChannel ?: return
        if (isVod) {
            exoPlayer?.currentPosition?.takeIf { it > 0 }?.let { startPositionMs = it }
            startStream(channel)
        } else {
            playChannel(channel)
        }
    }

    fun release() {
        exoPlayer?.release()
        exoPlayer = null
        currentChannel = null
    }
}
