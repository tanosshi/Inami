package com.tanos.inami.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.playback.SleepTimerController
import com.tanos.inami.playback.SleepTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val sleepTimerController: SleepTimerController,
) : ViewModel() {

    private val positionTick = MutableStateFlow(0L)

    private var tickerJob: Job? = null

    val uiState: StateFlow<PlayerUiState> =
        combine(
            playerController.state,
            sleepTimerController.state,
            positionTick,
        ) { playback, sleepTimer, _ ->
            PlayerUiState(
                playback = playback,
                sleepTimer = sleepTimer,
                isLiked = playback.currentSong?.id?.let { it in playback.favoriteSongIds } ?: false,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerUiState(),
        )

    /** True whenever there is a current song; lets the host place the [MiniPlayer] unconditionally. */
    val hasNowPlaying: StateFlow<Boolean> =
        playerController.state
            .map { it.currentSong != null }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        startPositionTicker()
    }


    fun playPause() {
        val playing = playerController.state.value.isPlaying
        if (playing) playerController.pause() else playerController.play()
    }

    fun skipToNext() = playerController.skipToNext()

    fun skipToPrevious() = playerController.skipToPrevious()

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs.coerceAtLeast(0L))

    fun seekToFraction(fraction: Float) {
        val duration = playerController.state.value.durationMs
        if (duration > 0L) {
            playerController.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
        }
    }

    fun playQueueIndex(index: Int) = playerController.seekToIndex(index)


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
        val songId = state.currentSong?.id ?: return
        playerController.setFavorite(songId, favorite = songId !in state.favoriteSongIds)
    }


    fun startSleepTimer(durationMs: Long) = sleepTimerController.start(durationMs, fadeOut = true)

    fun startSleepTimerEndOfTrack() = sleepTimerController.startEndOfTrack()

    fun extendSleepTimer(extraMs: Long) = sleepTimerController.extend(extraMs)

    fun cancelSleepTimer() = sleepTimerController.cancel()


    private fun startPositionTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                if (playerController.state.value.isPlaying) {
                    positionTick.value = positionTick.value + 1
                }
                delay(POSITION_TICK_MS)
            }
        }
    }

    override fun onCleared() {
        tickerJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val POSITION_TICK_MS = 500L
    }
}
