package com.tanos.inami.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.NoSponsorBlock
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamSongDownloader
import com.tanos.inami.data.message
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerState
import com.tanos.inami.playback.analysis.WaveformData
import com.tanos.inami.playback.analysis.WaveformRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val sleepTimerController: SleepTimerController,
    private val settingsRepository: SettingsRepository,
    private val streamSongDownloader: StreamSongDownloader,
    private val waveformRepository: WaveformRepository,
    private val telemetryRepository: TelemetryRepository,
    sponsorBlock: SponsorBlockRepository = NoSponsorBlock,
) : ViewModel() {

    val findingDownloadSources: StateFlow<Boolean> = streamSongDownloader.findingSources

    private val _downloadMessages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private val likeDownloadJobs = ConcurrentHashMap<Long, Job>()

    /** One-off notes about a download the user asked for, such as a missing download folder. */
    val downloadMessages: SharedFlow<String> = _downloadMessages.asSharedFlow()

    /** Amplitude envelope for any enabled WAVEFORM progress-bar state. */
    val waveform: StateFlow<WaveformData?> =
        combine(
            playerController.state.map { it.currentSong to it.isBuffering }.distinctUntilChanged(),
            settingsRepository.observeSettings().map { settings ->
                settings.progressBarStyle == ProgressBarStyle.WAVEFORM ||
                    (settings.progressBarStateStyles.draggingEnabled &&
                        settings.progressBarStateStyles.draggingStyle == ProgressBarStyle.WAVEFORM) ||
                    (settings.progressBarStateStyles.pausedEnabled &&
                        settings.progressBarStateStyles.pausedStyle == ProgressBarStyle.WAVEFORM)
            }.distinctUntilChanged(),
        ) { playback, needsWaveform -> Triple(playback.first, playback.second, needsWaveform) }
            .flatMapLatest { (song, buffering, needsWaveform) ->
                if (needsWaveform && !buffering && song != null) {
                    waveformRepository.waveformFor(song)
                } else {
                    flowOf(null)
                }
            }
            // Dropped once stopped so a reopened player never draws the previous song's waveform.
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), null)

    val skippedRanges: StateFlow<List<ClosedFloatingPointRange<Float>>> =
        combine(
            sponsorBlock.timeline,
            playerController.state.map { it.durationMs }.distinctUntilChanged(),
        ) { timeline, durationMs -> timeline.skippedFractions(durationMs) }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

    private val minimalQuickFilterEnabled = settingsRepository.observeSettings()
        .map { settings -> settings.minimalQuickFilterEnabled }
        .distinctUntilChanged()

    val uiState: StateFlow<PlayerUiState> =
        combine(
            playerController.state,
            playerController.positionState,
            sleepTimerController.state,
            minimalQuickFilterEnabled,
        ) { structural, position, sleepTimer, minimalQuickFilter ->
            playerUiState(structural.copy(positionMs = position.positionMs), sleepTimer, minimalQuickFilter)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerUiState(),
        )

    // Eager: the player composes from `.value` on open, so a stopped upstream would flash the previous song.
    val screenState: StateFlow<PlayerUiState> =
        combine(
            playerController.state,
            sleepTimerController.state,
            minimalQuickFilterEnabled,
        ) { playback, sleepTimer, minimalQuickFilter ->
            playerUiState(playback, sleepTimer, minimalQuickFilter)
        }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = PlayerUiState(),
            )

    val positionMs: StateFlow<Long> =
        playerController.positionState
            .map { it.positionMs }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    private fun playerUiState(
        playback: PlaybackState,
        sleepTimer: SleepTimerState,
        minimalQuickFilterEnabled: Boolean,
    ): PlayerUiState = PlayerUiState(
        playback = playback,
        sleepTimer = sleepTimer,
        isLiked = playback.currentSong?.id?.let { it in playback.favoriteSongIds } ?: false,
        minimalQuickFilterEnabled = minimalQuickFilterEnabled,
    )

    /** True whenever there is a current song; lets the host place the [MiniPlayer] unconditionally. */
    val hasNowPlaying: StateFlow<Boolean> =
        playerController.state
            .map { it.currentSong != null }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun playPause() {
        val playing = playerController.state.value.isPlaying
        recordAction(if (playing) "pause" else "play")
        if (playing) playerController.pause() else playerController.play()
    }

    fun skipToNext() {
        recordAction("next")
        playerController.skipToNext()
    }

    fun skipToPrevious() {
        recordAction("previous")
        playerController.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        recordAction("seek")
        playerController.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun seekToFraction(fraction: Float) {
        val duration = playerController.state.value.durationMs
        if (duration > 0L) {
            recordAction("seek")
            playerController.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
        }
    }

    fun playQueueIndex(index: Int) {
        recordAction("queueJump")
        playerController.seekToIndex(index)
    }

    fun moveQueueItem(from: Int, to: Int) {
        recordAction("queueMove")
        playerController.moveQueueItem(from, to)
    }

    fun removeQueueItem(index: Int) {
        recordAction("queueRemove")
        playerController.removeQueueItem(index)
    }

    fun retrySongRadio() {
        recordAction("songRadioRetry")
        playerController.retrySongRadio()
    }

    fun dismissSongRadio() {
        recordAction("songRadioDismiss")
        playerController.dismissSongRadio()
    }

    private fun recordAction(action: String) = telemetryRepository.record("playerAction", action)


    fun cycleRepeatMode() {
        val next = when (playerController.state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        playerController.setRepeatMode(next)
    }

    fun toggleShuffle() {
        playerController.setShuffleEnabled(!playerController.state.value.shuffleEnabled)
    }

    fun startOnlineRadioShuffle() = playerController.startOnlineRadioShuffle()


    fun toggleLike() {
        val state = playerController.state.value
        val song = state.currentSong ?: return
        val favorite = song.id !in state.favoriteSongIds
        recordAction(if (favorite) "like" else "unlike")
        playerController.setFavorite(song.id, favorite = favorite)
        likeDownloadJobs.remove(song.id)?.cancel()
        if (!favorite) {
            viewModelScope.launch { streamSongDownloader.cancelLikeDownload(song) }
            return
        }
        if (!streamSongDownloader.canDownload(song)) return
        val job = viewModelScope.launch {
            val actions = settingsRepository.observeSettings().first().likeActions
            if (com.tanos.inami.model.LikeAction.DOWNLOAD !in actions) return@launch
            // Liking and unliking straight away starts nothing.
            delay(LIKE_DOWNLOAD_SETTLE_MS)
            streamSongDownloader.downloadForLike(song).message(song.title)?.let(_downloadMessages::tryEmit)
        }
        likeDownloadJobs[song.id] = job
        job.invokeOnCompletion { likeDownloadJobs.remove(song.id, job) }
    }

    fun downloadCurrentSong() {
        val song = playerController.state.value.currentSong ?: return
        if (!streamSongDownloader.canDownload(song)) return
        viewModelScope.launch {
            streamSongDownloader.download(song).message(song.title)?.let(_downloadMessages::tryEmit)
        }
    }

    /** Telemetry: what time of day the sleep timer sheet gets opened. */
    fun onSleepTimerOpened() {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        telemetryRepository.record("sleepTimer", "openHour:%02d".format(hour))
    }

    private fun recordSleepTimerGenre() {
        val genre = playerController.state.value.currentSong?.genres?.firstOrNull() ?: "Unknown"
        telemetryRepository.record("sleepTimer", "genre:$genre")
        telemetryRepository.record("sleepTimer", "startHour:%02d".format(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)))
    }

    fun startSleepTimer(durationMs: Long) {
        recordSleepTimerGenre()
        sleepTimerController.start(durationMs, fadeOut = true)
    }

    fun startSleepTimerEndOfTrack() {
        recordSleepTimerGenre()
        sleepTimerController.startEndOfTrack()
    }

    fun extendSleepTimer(extraMs: Long) {
        telemetryRepository.record("sleepTimer", "extend")
        sleepTimerController.extend(extraMs)
    }

    fun cancelSleepTimer() {
        telemetryRepository.record("sleepTimer", "cancel")
        sleepTimerController.cancel()
    }

    private companion object {
        const val LIKE_DOWNLOAD_SETTLE_MS = 1_500L
    }
}
