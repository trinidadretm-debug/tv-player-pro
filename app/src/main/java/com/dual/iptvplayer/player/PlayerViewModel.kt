package com.dual.iptvplayer.player

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dual.iptvplayer.data.model.*
import com.dual.iptvplayer.data.preferences.ProgramReminder
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import com.dual.iptvplayer.utils.ChannelOrder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class PlayerViewModel(
    context: Context,
    private val channelRepository: ChannelRepository,
    private val epgRepository: EpgRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val exoPlayerManager = ExoPlayerManager(context)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var osdTimerJob: Job? = null
    private var playChannelJob: Job? = null
    private var osdTimeoutSeconds = 5
    private var autoRetryJob: Job? = null
    private var autoRetryAttempts = 0

    // Held CH+/CH-: channels fly by on screen, only the one the user stops at is opened
    private var startStreamJob: Job? = null
    private var lastZapAt = -FAST_ZAP_MS

    private var isSuspended = false
    private val appContext = context.applicationContext
    private val library = channelRepository.library

    private var numberJob: Job? = null
    private var noticeJob: Job? = null
    private var sleepJob: Job? = null
    private var vodJob: Job? = null

    // Other addresses of the current channel, tried in order when the one playing goes down
    private val channelSources = ChannelSources(context.applicationContext)
    private var sources: List<ChannelEntity> = emptyList()
    private var activeSource: ChannelEntity? = null
    private val failedUrls = HashSet<String>()
    private val workingSources = HashMap<String, ChannelEntity>() // address that worked last, while the app runs
    private var sourcesJob: Job? = null
    private var stableJob: Job? = null
    private var stallJob: Job? = null

    var areOsdButtonsFocused: Boolean = false

    /** Settings toggle: D-Pad UP/DOWN zaps channels in full-screen mode */
    var dpadChannelSwitch: Boolean = true
        private set

    private var cachedAllChannels: List<ChannelEntity> = emptyList()
    private var cachedFavorites: List<ChannelEntity> = emptyList()

    init {
        exoPlayerManager.onStatusChanged = { status ->
            when (status) {
                PlayerStatus.PLAYING -> {
                    autoRetryJob?.cancel()
                    stallJob?.cancel()
                    if (stableJob?.isActive != true && _uiState.value.vod == null) startStableTimer()
                }
                PlayerStatus.CONNECTING, PlayerStatus.BUFFERING -> startStallTimer()
                else -> stallJob?.cancel()
            }
            _uiState.update {
                // The IDLE that follows an error must not hide the error dialog or a pending reconnection
                val keepCurrent = status == PlayerStatus.IDLE &&
                    (autoRetryJob?.isActive == true || it.status == PlayerStatus.ERROR)
                if (keepCurrent) it
                else it.copy(status = status, errorMessage = null, retryCount = autoRetryAttempts)
            }
        }

        exoPlayerManager.onError = { message, isRecoverable ->
            stableJob?.cancel()
            stallJob?.cancel()
            val isVod = _uiState.value.vod != null
            // With another address at hand don't insist: one quick reconnection and move on
            val hasAlternative = nextUntriedSource() != null
            val maxRetries = if (hasAlternative) 1 else MAX_AUTO_RETRIES
            when {
                isRecoverable && autoRetryAttempts < maxRetries -> scheduleAutoRetry()
                hasAlternative -> switchToNextSource()
                else -> _uiState.update {
                    if (!isVod) noteChannelIsDown()
                    it.copy(
                        status = PlayerStatus.ERROR,
                        errorMessage = if (sources.size > 1) "Ninguna de las ${sources.size} fuentes de este canal responde ahora" else message
                    )
                }
            }
        }

        exoPlayerManager.onVideoSizeDetected = { is43, height ->
            _uiState.update { it.copy(is4to3 = is43, videoHeight = height) }
        }

        exoPlayerManager.onTracksChanged = { audio, text ->
            _uiState.update { it.copy(audioTracks = audio, textTracks = text) }
        }

        exoPlayerManager.onVodEnded = {
            _uiState.value.vod?.let { library?.setVodPosition(it.key, 0L) }
            _uiState.update { it.copy(status = PlayerStatus.IDLE) }
        }

        library?.let { store ->
            viewModelScope.launch { store.reminders.collectLatest { announceReminders(it) } }
        }

        viewModelScope.launch {
            channelRepository.getAllChannelsFlow().collect { list ->
                cachedAllChannels = list
                relinkCurrentChannel(list)
            }
        }

        viewModelScope.launch {
            channelRepository.getFavoritesFlow().collect { list ->
                cachedFavorites = list
                // Also covers favorites changed from the quick channel list while this channel plays
                _uiState.update { state ->
                    state.copy(isFavorite = list.any { it.id == state.currentChannel?.id })
                }
            }
        }

        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                osdTimeoutSeconds = settings.osdTimeoutSeconds
                dpadChannelSwitch = settings.dpadChannelSwitch
                exoPlayerManager.applyPlaybackSettings(settings.bufferProfile, settings.decoderMode)
                val ratio = try {
                    AspectRatioMode.valueOf(settings.aspectRatio)
                } catch (e: Exception) {
                    AspectRatioMode.FIT
                }
                _uiState.update { it.copy(aspectRatio = ratio) }
            }
        }
    }

    /** A playlist re-sync recreates channels with new ids: keep pointing at the one playing, without restarting it */
    private fun relinkCurrentChannel(channels: List<ChannelEntity>) {
        val current = _uiState.value.currentChannel ?: return
        if (channels.any { it.id == current.id }) return
        val updated = channels.firstOrNull { it.streamUrl == current.streamUrl && it.name == current.name }
            ?: channels.firstOrNull { it.streamUrl == current.streamUrl }
            ?: return
        _uiState.update { state ->
            state.copy(currentChannel = updated, isFavorite = cachedFavorites.any { it.id == updated.id })
        }
    }

    fun playChannel(channel: ChannelEntity, keepOverlays: Boolean = false) {
        // Cancel any pending EPG/metadata job and reconnection attempts of the previous channel
        playChannelJob?.cancel()
        vodJob?.cancel()
        numberJob?.cancel()
        autoRetryJob?.cancel()
        autoRetryAttempts = 0
        areOsdButtonsFocused = false
        isSuspended = false
        stableJob?.cancel()
        stallJob?.cancel()
        failedUrls.clear()
        sources = emptyList()
        // The usual address failed before in this session: start with the one that worked
        val source = workingSources[ChannelSources.keyOf(channel)] ?: channel
        activeSource = source

        // 1. Instantly trigger ExoPlayer stream connection & UI state
        _uiState.update {
            it.copy(
                currentChannel = channel,
                currentProgram = null,
                nextProgram = null,
                isOsdVisible = if (keepOverlays) false else true,
                isQuickChannelListVisible = if (keepOverlays) it.isQuickChannelListVisible else false,
                isQuickEpgVisible = if (keepOverlays) it.isQuickEpgVisible else false,
                isPlaylistManagerVisible = false,
                isOptionsVisible = false,
                vod = null,
                audioTracks = emptyList(),
                textTracks = emptyList(),
                typedNumber = "",
                is4to3 = false,
                videoHeight = 0,
                sourceNumber = 1,
                sourceCount = 1,
                status = PlayerStatus.CONNECTING,
                errorMessage = null
            )
        }

        val now = SystemClock.elapsedRealtime()
        val isFastZapping = now - lastZapAt < FAST_ZAP_MS
        lastZapAt = now
        startStreamJob?.cancel()
        if (isFastZapping) {
            startStreamJob = viewModelScope.launch {
                delay(FAST_ZAP_MS)
                exoPlayerManager.playChannel(source)
            }
        } else {
            exoPlayerManager.playChannel(source)
        }

        sourcesJob?.cancel()
        sourcesJob = viewModelScope.launch {
            if (isFastZapping) delay(FAST_ZAP_MS)
            sources = channelSources.sourcesFor(channel, cachedAllChannels)
            publishSource()
        }

        if (!keepOverlays) {
            startOsdTimer()
        }

        // 2. Favorite, history and guide in background, without blocking the video
        playChannelJob = viewModelScope.launch {
            launch {
                val isFav = channelRepository.isFavorite(channel.id)
                _uiState.update { if (it.currentChannel?.id == channel.id) it.copy(isFavorite = isFav) else it }
            }
            launch {
                settingsRepository.setLastChannelId(channel.id)
                delay(HISTORY_DELAY_MS) // channels just passed by don't belong in "Recientes"
                channelRepository.recordHistory(_uiState.value.currentChannel?.id ?: channel.id)
            }
            // Keeps "now / next" true while the channel stays on, and reloads it when a new guide arrives
            epgRepository.guideVersion.collectLatest { keepProgramsUpdated(channel) }
        }
    }

    private suspend fun keepProgramsUpdated(channel: ChannelEntity) {
        while (true) {
            val (current, next) = epgRepository.getCurrentAndNextProgram(channel.tvgId, channel.name, channel.groupTitle)
            _uiState.update {
                // By address: a playlist re-sync gives the same channel a new id
                if (it.currentChannel?.streamUrl == channel.streamUrl) it.copy(currentProgram = current, nextProgram = next) else it
            }
            val nextChange = current?.endEpochMillis ?: next?.startEpochMillis ?: Long.MAX_VALUE
            delay((nextChange - System.currentTimeMillis()).coerceIn(MIN_PROGRAM_CHECK_MS, MAX_PROGRAM_CHECK_MS))
        }
    }

    /** Going to the main menu: stop the stream but remember the channel */
    fun suspendPlayback() {
        startStreamJob?.cancel()
        autoRetryJob?.cancel()
        stableJob?.cancel()
        stallJob?.cancel()
        closeAllOverlays()
        isSuspended = true
        exoPlayerManager.stop()
    }

    /** Back from the main menu without choosing another channel */
    fun resumePlayback() {
        if (!isSuspended) return
        lastZapAt = -FAST_ZAP_MS
        _uiState.value.currentChannel?.let { playChannel(it) }
    }

    /** The file picker stopped the video; unlike [playChannel] this keeps the open screens */
    fun resumeAfterFilePicker() {
        if (!isSuspended) exoPlayerManager.retry()
    }

    private fun closeAllOverlays() {
        hideOsd()
        _uiState.update {
            it.copy(isQuickChannelListVisible = false, isQuickEpgVisible = false, isPlaylistManagerVisible = false, isOptionsVisible = false)
        }
    }

    fun setSelectedCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun nextChannel() = zap(1)

    fun prevChannel() = zap(-1)

    private fun zap(step: Int) {
        val current = _uiState.value.currentChannel ?: return
        val inCategory = when (val category = _uiState.value.selectedCategory) {
            "ALL" -> cachedAllChannels
            "FAVORITES" -> cachedFavorites
            else -> cachedAllChannels.filter { it.groupTitle.equals(category, ignoreCase = true) }
        }
        var list = inCategory.ifEmpty { cachedAllChannels }
        if (list.isEmpty()) return
        // Just hidden for being down: continue from the place it had, not from channel 1
        if (list.none { it.id == current.id }) list = ChannelOrder.sort(list + current)
        val index = list.indexOfFirst { it.id == current.id }
        playChannel(list[(index + step + list.size) % list.size], keepOverlays = _uiState.value.isQuickChannelListVisible)
    }

    fun toggleFavorite() {
        val channel = _uiState.value.currentChannel ?: return
        // Instant feedback; the favorites flow confirms it once the write lands
        _uiState.update { it.copy(isFavorite = !it.isFavorite) }
        channelRepository.toggleFavoriteInBackground(channel.id)
        keepOsdVisible()
    }

    fun togglePlayPause() {
        exoPlayerManager.togglePlayPause()
        keepOsdVisible()
    }

    fun toggleMute() {
        val muted = exoPlayerManager.toggleMute()
        _uiState.update { it.copy(isMuted = muted) }
        keepOsdVisible()
    }

    fun setAspectRatio(mode: AspectRatioMode) {
        _uiState.update { it.copy(aspectRatio = mode) }
        viewModelScope.launch {
            settingsRepository.setAspectRatio(mode.name)
        }
        keepOsdVisible()
    }

    fun cycleAspectRatio() {
        val modes = AspectRatioMode.values()
        val currentIdx = modes.indexOf(_uiState.value.aspectRatio)
        val nextIdx = (currentIdx + 1) % modes.size
        setAspectRatio(modes[nextIdx])
    }

    fun showOsd() {
        areOsdButtonsFocused = false
        _uiState.update {
            it.copy(
                isOsdVisible = true,
                isQuickChannelListVisible = false,
                isQuickEpgVisible = false
            )
        }
        startOsdTimer()
    }

    /** Like [showOsd], but an OSD already on screen keeps the focus on the button just pressed */
    private fun keepOsdVisible() {
        if (_uiState.value.isOsdVisible) startOsdTimer() else showOsd()
    }

    fun hideOsd() {
        areOsdButtonsFocused = false
        osdTimerJob?.cancel()
        _uiState.update { it.copy(isOsdVisible = false) }
    }

    /** Restart the OSD auto-hide timer (called when user navigates OSD buttons) */
    fun resetOsdTimer() {
        if (_uiState.value.isOsdVisible) {
            startOsdTimer()
        }
    }

    fun toggleOsd() {
        if (_uiState.value.isOsdVisible) {
            hideOsd()
        } else {
            showOsd()
        }
    }

    fun toggleQuickChannelList() {
        _uiState.update {
            it.copy(
                isQuickChannelListVisible = !it.isQuickChannelListVisible,
                isOsdVisible = false,
                isQuickEpgVisible = false
            )
        }
    }

    fun toggleQuickEpg() {
        _uiState.update {
            it.copy(
                isQuickEpgVisible = !it.isQuickEpgVisible,
                isOsdVisible = false,
                isQuickChannelListVisible = false
            )
        }
    }

    fun togglePlaylistManager() {
        _uiState.update {
            it.copy(
                isPlaylistManagerVisible = !it.isPlaylistManagerVisible,
                isOptionsVisible = false,
                isOsdVisible = false,
                isQuickChannelListVisible = false,
                isQuickEpgVisible = false
            )
        }
    }

    fun closeOverlays(): Boolean {
        val state = _uiState.value
        return when {
            state.isOptionsVisible -> {
                _uiState.update { it.copy(isOptionsVisible = false) }
                true
            }
            state.isPlaylistManagerVisible -> {
                _uiState.update { it.copy(isPlaylistManagerVisible = false) }
                true
            }
            state.isQuickEpgVisible -> {
                _uiState.update { it.copy(isQuickEpgVisible = false) }
                true
            }
            state.isQuickChannelListVisible -> {
                _uiState.update { it.copy(isQuickChannelListVisible = false) }
                true
            }
            state.isOsdVisible -> {
                hideOsd()
                true
            }
            else -> false
        }
    }

    fun retry() {
        autoRetryJob?.cancel()
        autoRetryAttempts = 0
        failedUrls.clear()
        exoPlayerManager.retry()
        showOsd()
    }

    /** Silent reconnection with exponential backoff (1s, 2s, 4s) before surfacing the error dialog */
    private fun scheduleAutoRetry() {
        val channelId = _uiState.value.currentChannel?.id
        val vodKey = _uiState.value.vod?.key
        val backoffMs = 1000L shl autoRetryAttempts
        autoRetryAttempts++
        _uiState.update {
            it.copy(status = PlayerStatus.CONNECTING, errorMessage = null, retryCount = autoRetryAttempts)
        }
        autoRetryJob?.cancel()
        autoRetryJob = viewModelScope.launch {
            delay(backoffMs)
            if (_uiState.value.currentChannel?.id == channelId && _uiState.value.vod?.key == vodKey) {
                exoPlayerManager.retry()
            }
        }
    }

    private fun nextUntriedSource(): ChannelEntity? {
        val active = activeSource?.streamUrl
        return sources.firstOrNull { it.streamUrl != active && it.streamUrl !in failedUrls }
    }

    private fun switchToNextSource() {
        val next = nextUntriedSource() ?: return
        activeSource?.let { failedUrls.add(it.streamUrl) }
        playSource(next)
    }

    /** OSD button: the picture is bad or it is not the right channel, so try the next address (goes around) */
    fun cycleSource() {
        if (sources.size < 2) return
        failedUrls.clear()
        val current = sources.indexOfFirst { it.streamUrl == activeSource?.streamUrl }
        playSource(sources[(current + 1) % sources.size])
        keepOsdVisible()
    }

    private fun playSource(source: ChannelEntity) {
        startStreamJob?.cancel()
        autoRetryJob?.cancel()
        stableJob?.cancel()
        stallJob?.cancel()
        autoRetryAttempts = 0
        activeSource = source
        _uiState.update { it.copy(status = PlayerStatus.CONNECTING, errorMessage = null, is4to3 = false, videoHeight = 0) }
        publishSource()
        exoPlayerManager.playChannel(source)
    }

    private fun publishSource() {
        val number = sources.indexOfFirst { it.streamUrl == activeSource?.streamUrl } + 1
        _uiState.update { it.copy(sourceNumber = number.coerceAtLeast(1), sourceCount = sources.size.coerceAtLeast(1)) }
    }

    /** An address only counts as good after playing for a while: some give two seconds of video and drop */
    private fun startStableTimer() {
        stableJob = viewModelScope.launch {
            delay(STABLE_AFTER_MS)
            autoRetryAttempts = 0
            failedUrls.clear()
            val channel = _uiState.value.currentChannel ?: return@launch
            val source = activeSource ?: return@launch
            library?.recordSuccess(channel.streamUrl)
            val key = ChannelSources.keyOf(channel)
            if (source.streamUrl == channel.streamUrl) workingSources.remove(key) else workingSources[key] = source
        }
    }

    /** Servers that accept the connection but never send video raise no error at all */
    private fun startStallTimer() {
        if (stallJob?.isActive == true) return
        stallJob = viewModelScope.launch {
            delay(STALL_TIMEOUT_MS)
            if (nextUntriedSource() != null) {
                stallJob = null
                stableJob?.cancel()
                switchToNextSource()
            }
        }
    }

    private fun startOsdTimer() {
        osdTimerJob?.cancel()
        osdTimerJob = viewModelScope.launch {
            delay(osdTimeoutSeconds * 1000L)
            _uiState.update { it.copy(isOsdVisible = false) }
        }
    }

    // ── Channel number typed with the remote ──

    fun typeDigit(digit: Int) {
        val typed = (_uiState.value.typedNumber + digit).takeLast(MAX_NUMBER_DIGITS)
        _uiState.update { it.copy(typedNumber = typed, notice = null) }
        numberJob?.cancel()
        numberJob = viewModelScope.launch {
            delay(NUMBER_WAIT_MS)
            tuneTypedNumber()
        }
    }

    fun clearTypedNumber() {
        numberJob?.cancel()
        _uiState.update { it.copy(typedNumber = "") }
    }

    /** The number shown on screen (tvg-chno). Repeated numbers: the category being watched first, then display order */
    fun tuneTypedNumber() {
        val number = _uiState.value.typedNumber.toIntOrNull()
        clearTypedNumber()
        if (number == null) return
        val matches = cachedAllChannels.filter { it.channelNumber == number }
        val current = _uiState.value.currentChannel
        val target = matches.firstOrNull { it.groupTitle == _uiState.value.selectedCategory }
            ?: matches.firstOrNull { it.groupTitle == current?.groupTitle }
            ?: matches.firstOrNull()
        when {
            target == null -> showNotice("No hay ningún canal con el número $number")
            target.id == current?.id -> showOsd()
            else -> playChannel(target)
        }
    }

    fun showNotice(text: String) {
        _uiState.update { it.copy(notice = text) }
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(NOTICE_MS)
            _uiState.update { it.copy(notice = null) }
        }
    }

    // ── "Más" panel ──

    fun toggleOptions() {
        areOsdButtonsFocused = false
        _uiState.update {
            it.copy(
                isOptionsVisible = !it.isOptionsVisible,
                isOsdVisible = false,
                isQuickChannelListVisible = false,
                isQuickEpgVisible = false,
                isPlaylistManagerVisible = false
            )
        }
    }

    fun cycleAudio() {
        val tracks = _uiState.value.audioTracks
        if (tracks.size < 2) return
        exoPlayerManager.selectAudio(tracks[(tracks.indexOfFirst { it.isSelected } + 1) % tracks.size])
    }

    /** Off → each subtitle track → off */
    fun cycleSubtitles() {
        val tracks = _uiState.value.textTracks
        exoPlayerManager.selectText(tracks.getOrNull(tracks.indexOfFirst { it.isSelected } + 1))
    }

    fun cycleAspectRatioQuietly() {
        val modes = AspectRatioMode.entries
        val next = modes[(modes.indexOf(_uiState.value.aspectRatio) + 1) % modes.size]
        _uiState.update { it.copy(aspectRatio = next) }
        viewModelScope.launch { settingsRepository.setAspectRatio(next.name) }
    }

    // ── Sleep timer ──

    fun cycleSleepTimer() =
        setSleepTimer(SLEEP_OPTIONS[(SLEEP_OPTIONS.indexOf(_uiState.value.sleepMinutes) + 1) % SLEEP_OPTIONS.size])

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        _uiState.update { it.copy(sleepMinutes = minutes, isSleepWarningVisible = false) }
        if (minutes <= 0) return
        sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L - SLEEP_WARNING_MS)
            _uiState.update { it.copy(isSleepWarningVisible = true) }
            delay(SLEEP_WARNING_MS)
            exoPlayerManager.stop()
            _uiState.update { it.copy(isSleepWarningVisible = false, sleepMinutes = 0, isSleepDue = true) }
        }
    }

    // ── Program reminders ──

    private suspend fun announceReminders(reminders: List<ProgramReminder>) {
        for (reminder in reminders.sortedBy { it.startsAt }) {
            delay((reminder.startsAt - REMINDER_LEAD_MS - System.currentTimeMillis()).coerceAtLeast(0))
            // Nobody is watching a channel now: wait for them to come back
            while (isSuspended || _uiState.value.vod != null || _uiState.value.currentChannel == null) delay(1_000)
            if (System.currentTimeMillis() < reminder.endsAt) {
                _uiState.update { it.copy(reminder = reminder) }
                delay(REMINDER_VISIBLE_MS)
            }
            dismissReminder(reminder)
        }
    }

    private fun dismissReminder(reminder: ProgramReminder) {
        _uiState.update { if (it.reminder == reminder) it.copy(reminder = null) else it }
        library?.removeReminder(reminder)
    }

    fun answerReminder(watch: Boolean) {
        val reminder = _uiState.value.reminder ?: return
        val channel = cachedAllChannels.firstOrNull { it.streamUrl == reminder.channelUrl }
            ?: cachedAllChannels.firstOrNull { it.name == reminder.channelName }
        dismissReminder(reminder)
        if (!watch) return
        if (channel != null) playChannel(channel) else showNotice("El canal ${reminder.channelName} ya no está en la lista")
    }

    // ── Channels that are down ──

    private fun noteChannelIsDown() {
        val channel = _uiState.value.currentChannel ?: return
        // Without Internet everything fails: that says nothing about the channel
        if (library != null && ChannelHealthChecker.hasInternet(appContext)) library.recordFailure(channel.streamUrl)
    }

    // ── Movies and series ──

    private var channelBeforeVod: ChannelEntity? = null

    fun playVod(item: VodItem) {
        listOf(playChannelJob, startStreamJob, sourcesJob, autoRetryJob, stableJob, stallJob, numberJob, vodJob).forEach { it?.cancel() }
        if (_uiState.value.vod == null) channelBeforeVod = _uiState.value.currentChannel
        autoRetryAttempts = 0
        sources = emptyList()
        activeSource = null
        isSuspended = false
        val start = library?.vodPosition(item.key) ?: 0L
        _uiState.update {
            it.copy(
                vod = item, status = PlayerStatus.CONNECTING, errorMessage = null, isOsdVisible = false, videoHeight = 0, is4to3 = false,
                audioTracks = emptyList(), textTracks = emptyList(), playbackPositionMs = start, durationMs = 0L
            )
        }
        exoPlayerManager.playVod(item.url, start)
        vodJob = viewModelScope.launch {
            var ticks = 0
            while (true) {
                delay(1_000)
                _uiState.update { it.copy(playbackPositionMs = exoPlayerManager.positionMs, durationMs = exoPlayerManager.durationMs) }
                if (++ticks % 10 == 0) saveVodPosition()
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        val target = (exoPlayerManager.positionMs + deltaMs).coerceAtLeast(0)
        exoPlayerManager.seekTo(target)
        _uiState.update { it.copy(playbackPositionMs = target) }
    }

    private fun saveVodPosition() {
        val state = _uiState.value
        val item = state.vod ?: return
        if (state.durationMs <= 0) return
        // The first seconds and the closing credits count as "from the beginning"
        val position = state.playbackPositionMs
        library?.setVodPosition(item.key, if (position < 30_000 || position > state.durationMs * 0.95) 0L else position)
    }

    /** Leaves the movie; the channel watched before comes back when the user returns to the live screen */
    fun stopVod() {
        if (_uiState.value.vod == null) return
        saveVodPosition()
        vodJob?.cancel()
        autoRetryJob?.cancel()
        exoPlayerManager.stop()
        _uiState.update { it.copy(vod = null, status = PlayerStatus.IDLE, errorMessage = null, currentChannel = channelBeforeVod) }
        isSuspended = true
    }

    override fun onCleared() {
        saveVodPosition()
        super.onCleared()
        osdTimerJob?.cancel()
        autoRetryJob?.cancel()
        startStreamJob?.cancel()
        exoPlayerManager.release()
    }

    private companion object {
        const val MAX_AUTO_RETRIES = 3
        const val FAST_ZAP_MS = 300L
        const val NUMBER_WAIT_MS = 1_800L
        const val MAX_NUMBER_DIGITS = 5
        const val NOTICE_MS = 2_500L
        const val SLEEP_WARNING_MS = 60_000L
        val SLEEP_OPTIONS = listOf(0, 15, 30, 60, 90, 120)
        const val REMINDER_LEAD_MS = 60_000L
        const val REMINDER_VISIBLE_MS = 90_000L
        const val STABLE_AFTER_MS = 10_000L
        const val STALL_TIMEOUT_MS = 20_000L
        const val HISTORY_DELAY_MS = 5_000L
        const val MIN_PROGRAM_CHECK_MS = 15_000L
        const val MAX_PROGRAM_CHECK_MS = 5 * 60_000L
    }
}
