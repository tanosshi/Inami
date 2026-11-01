package com.tanos.inami.feature.player

import java.util.Optional
import kotlin.jvm.optionals.getOrNull
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerState
import com.tanos.inami.playback.analysis.WaveformData
import com.tanos.inami.playback.analysis.WaveformRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
    private val downloadRepository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    private val soulseekController: Optional<SoulseekDownloadController>,
    private val waveformRepository: WaveformRepository,
    private val telemetryRepository: TelemetryRepository,
) : ViewModel() {

    private val _findingDownloadSources = MutableStateFlow(false)
    val findingDownloadSources: StateFlow<Boolean> = _findingDownloadSources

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

    val uiState: StateFlow<PlayerUiState> =
        combine(
            playerController.state,
            playerController.positionState,
            sleepTimerController.state,
        ) { structural, position, sleepTimer ->
            playerUiState(structural.copy(positionMs = position.positionMs), sleepTimer)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerUiState(),
        )

    // Eager: the player composes from `.value` on open, so a stopped upstream would flash the previous song.
    val screenState: StateFlow<PlayerUiState> =
        combine(playerController.state, sleepTimerController.state) { playback, sleepTimer -> playerUiState(playback, sleepTimer) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = PlayerUiState(),
            )

    val positionMs: StateFlow<Long> =
        playerController.positionState
            .map { it.positionMs }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    private fun playerUiState(playback: PlaybackState, sleepTimer: SleepTimerState): PlayerUiState = PlayerUiState(
        playback = playback,
        sleepTimer = sleepTimer,
        isLiked = playback.currentSong?.id?.let { it in playback.favoriteSongIds } ?: false,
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


    fun toggleLike() {
        val state = playerController.state.value
        val song = state.currentSong ?: return
        val favorite = song.id !in state.favoriteSongIds
        recordAction(if (favorite) "like" else "unlike")
        playerController.setFavorite(song.id, favorite = favorite)
        if (favorite) downloadCurrentSong()
    }

    fun downloadCurrentSong() {
        val song = playerController.state.value.currentSong ?: return
        if (song.source == SongSource.STREAM && song.streamSourceUrl != null && !_findingDownloadSources.value) {
            viewModelScope.launch {
                val settings = settingsRepository.observeSettings().first()
                telemetryRepository.record("download", "request:${settings.streamLikeDownloadSource.name}")
                when (settings.streamLikeDownloadSource) {
                    StreamLikeDownloadSource.SOULSEEK -> if (soulseekController.isPresent) {
                        _findingDownloadSources.value = true
                        try {
                            runCatching {
                                soulseekController.get().startDownload(
                                    track = RemoteTrack(
                                        sourceId = song.id.toString(),
                                        sourceUrl = song.streamSourceUrl.orEmpty(),
                                        title = song.title,
                                        artist = song.artist.takeIf { it.isNotBlank() },
                                        album = song.album.takeIf { it.isNotBlank() },
                                        durationMs = song.durationMs,
                                        thumbnailUrl = song.artworkUri,
                                        backend = song.streamSourceBackend ?: StreamSource.YT_DLP,
                                    ),
                                    format = settings.defaultDownloadFormat,
                                )
                            }
                        } finally {
                            _findingDownloadSources.value = false
                        }
                    }
                    StreamLikeDownloadSource.YOUTUBE_MUSIC -> runCatching {
                        song.toStreamDownloadRequest(settings)
                            ?.let { downloadRepository.enqueue(it) }
                    }
                }
            }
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


}
