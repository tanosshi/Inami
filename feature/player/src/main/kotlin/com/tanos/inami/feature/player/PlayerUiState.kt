package com.tanos.inami.feature.player

import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.SleepTimerState

data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val sleepTimer: SleepTimerState = SleepTimerState.Inactive,
    val isLiked: Boolean = false,
) {
    val currentSong: Song? get() = playback.currentSong
    val isPlaying: Boolean get() = playback.isPlaying || playback.isBuffering
    val isBuffering: Boolean get() = playback.isBuffering
    val isStreamingBuffering: Boolean
        get() = playback.isBufferingIndicatorVisible && currentSong?.source == SongSource.STREAM
    val positionMs: Long get() = playback.positionMs
    val durationMs: Long get() = playback.durationMs
    val queue: List<Song> get() = playback.queue
    val currentIndex: Int get() = playback.currentIndex
    val repeatMode: RepeatMode get() = playback.repeatMode
    val shuffleEnabled: Boolean get() = playback.shuffleEnabled

    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val hasNext: Boolean
        get() = when (repeatMode) {
            RepeatMode.OFF -> currentIndex >= 0 && currentIndex < queue.lastIndex
            else -> queue.isNotEmpty()
        }

    val hasPrevious: Boolean
        get() = when (repeatMode) {
            RepeatMode.OFF -> currentIndex > 0
            else -> queue.isNotEmpty()
        }

    val sleepTimerActive: Boolean get() = sleepTimer !is SleepTimerState.Inactive
}

internal fun formatTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

internal fun SleepTimerState.remainingLabel(): String? = when (this) {
    is SleepTimerState.Inactive -> null
    is SleepTimerState.EndOfTrack -> "End of track"
    is SleepTimerState.Running -> formatTime(remainingMs.coerceAtLeast(0L))
}
