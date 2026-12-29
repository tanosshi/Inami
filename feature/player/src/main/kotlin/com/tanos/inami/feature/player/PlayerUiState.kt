package com.tanos.inami.feature.player

import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.RecommendationSource
import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.SongRadioState
import com.tanos.inami.model.YouTubeRecommendationMode
import com.tanos.inami.model.hasNextSong
import com.tanos.inami.model.hasPreviousSong
import com.tanos.inami.playback.SleepTimerState

data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val sleepTimer: SleepTimerState = SleepTimerState.Inactive,
    val ambienceOn: Boolean = false,
    val isLiked: Boolean = false,
    val minimalQuickFilterEnabled: Boolean = false,
    val rate: PlaybackRate = PlaybackRate(),
    /** Set while a playlist's More like this rail built the queue: the like slot adds to that playlist instead. */
    val suggestionAdd: SuggestionAdd? = null,
) {
    /** True when the like slot is an add-to-playlist control rather than a like. */
    val isSuggestionAdd: Boolean get() = suggestionAdd != null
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
    val smartShuffleEnabled: Boolean get() = playback.smartShuffleEnabled
    val smartQueuePreparing: Boolean get() = playback.smartQueuePreparing
    val onlineRadioShuffle: Boolean get() = playback.onlineRadioShuffle && playback.shuffleEnabled

    /** What holding a shuffle button does; null while holding it has nothing to offer. */
    fun holdForRadio(start: () -> Unit): (() -> Unit)? =
        start.takeIf { playback.onlineRadioOnHold && !onlineRadioShuffle }

    val canRetryRadio: Boolean
        get() = when (val radio = playback.songRadioState) {
            is SongRadioState.Failed -> radio.canRetry
            is SongRadioState.WaitingForConnection -> true
            else -> false
        }
    val radioTitle: String?
        get() = when (playback.songRadioState) {
            SongRadioState.Idle -> null
            is SongRadioState.Building -> "Song Radio"
            is SongRadioState.Ready -> "Song Radio"
            is SongRadioState.WaitingForConnection -> "Song Radio"
            is SongRadioState.Failed -> "Song Radio"
        }
    val isRadioBuilding: Boolean get() = playback.songRadioState is SongRadioState.Building
    val radioSubtitle: String?
        get() = when (val radio = playback.songRadioState) {
            SongRadioState.Idle -> null
            is SongRadioState.Building -> "Building from ${radio.seed.title}"
            is SongRadioState.Ready -> when {
                radio.session.providerHealth.reconnectRequired ->
                    "Using anonymous recommendations · reconnect YouTube Music"
                radio.source == RecommendationSource.NEWPIPE_RELATED -> "Using related-video fallback"
                radio.session.lastFmMode != com.tanos.inami.model.LastFmRecommendationMode.NONE ->
                    "Improved with Last.fm"
                radio.session.youtubeMode == YouTubeRecommendationMode.AUTHENTICATED ->
                    "Personalized with YouTube Music"
                else -> "Using anonymous recommendations"
            }
            is SongRadioState.WaitingForConnection -> "Waiting for connection"
            is SongRadioState.Failed -> "Couldn’t build radio"
        }

    val progressFraction: Float get() = playbackFraction(positionMs, durationMs)

    val hasNext: Boolean get() = playback.hasNextSong

    val hasPrevious: Boolean get() = playback.hasPreviousSong

    val sleepTimerActive: Boolean get() = sleepTimer !is SleepTimerState.Inactive
}

data class SuggestionAdd(
    val playlistName: String,
    val added: Boolean,
)

fun formatTime(ms: Long): String {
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

/** The changed speed or pitch the top bar shows; null while songs play as recorded or the look hides it. */
internal fun PlayerUiState.speedNote(style: PlayerStyle): PlaybackRate? =
    rate.takeIf { style.showSpeedNote && !it.isNormal }

internal fun PlayerUiState.timerNote(): String? =
    sleepTimer.takeIf { it is SleepTimerState.Running }?.remainingLabel()

fun SleepTimerState.remainingLabel(): String? = when (this) {
    is SleepTimerState.Inactive -> null
    is SleepTimerState.EndOfTrack -> "End of track"
    is SleepTimerState.Running -> formatTime(remainingMs.coerceAtLeast(0L))
    is SleepTimerState.Paused -> "Paused · ${formatTime(remainingMs.coerceAtLeast(0L))}"
}

/** Read out by TalkBack for holding a shuffle button. */
const val HOLD_SHUFFLE_LABEL = "Start Radio"
