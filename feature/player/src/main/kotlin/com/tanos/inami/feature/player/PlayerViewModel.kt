package com.tanos.inami.feature.player

import kotlinx.coroutines.flow.mapLatest
import com.tanos.inami.data.analysis.SongAnalysisRepository
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.NoSponsorBlock
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SponsorBlockRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamSongDownloader
import com.tanos.inami.data.message
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.SuggestionPlaylist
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
import kotlinx.coroutines.flow.asStateFlow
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
    private val playlistRepository: PlaylistRepository,
    private val songAnalysisRepository: SongAnalysisRepository,
    sponsorBlock: SponsorBlockRepository = NoSponsorBlock,
) : ViewModel() {

    val findingDownloadSources: StateFlow<Boolean> = streamSongDownloader.findingSources

    private val _downloadMessages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    private val likeDownloadJobs = ConcurrentHashMap<Long, Job>()

    val downloadMessages: SharedFlow<String> = _downloadMessages.asSharedFlow()

    private val _sleepTimerHintMinutes = MutableStateFlow<Int?>(null)

    /** The sleep-timer minute picked most often lately; only tints that chip, it never starts anything. */
    val sleepTimerHintMinutes: StateFlow<Int?> = _sleepTimerHintMinutes.asStateFlow()

    /**
     * The measured beat of the playing song while beat haptics are on; null whenever ticks must stop (paused, off,
     * streamed, or no beat steady enough to trust).
     */
    val beatGrid: StateFlow<BeatGrid?> =
        combine(
            playerController.state.map { it.currentSong to it.isPlaying }.distinctUntilChanged(),
            settingsRepository.observeSettings().map { it.beatHapticsEnabled }.distinctUntilChanged(),
        ) { (song, playing), enabled -> song?.takeIf { enabled && playing && it.source == SongSource.LOCAL && it.id > 0L } }
            .distinctUntilChanged()
            .mapLatest { song ->
                song?.let { songAnalysisRepository.analysis(it.id) }
                    ?.takeIf { it.isCurrent && it.hasReliableBeat }
                    ?.let { BeatGrid(it.songId, it.bpm, it.beatAnchorsMs) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), null)

    fun livePositionMs(): Long {
        val sample = playerController.positionState.value
        if (!playerController.state.value.isPlaying || sample.sampledAtElapsedRealtimeMs <= 0L) return sample.positionMs
        return sample.positionMs + (SystemClock.elapsedRealtime() - sample.sampledAtElapsedRealtimeMs).coerceAtLeast(0L)
    }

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

    private val suggestionPlaylistTrackIds: StateFlow<Set<String>> = playerController.state
        .map { it.suggestionPlaylist?.playlistId }
        .distinctUntilChanged()
        .flatMapLatest { playlistId ->
            if (playlistId == null) {
                flowOf(emptySet<String>())
            } else {
                playlistRepository.observeResolvedOnlineTracks(playlistId)
                    .map { tracks -> tracks.mapTo(HashSet()) { it.sourceId } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val uiState: StateFlow<PlayerUiState> =
        combine(
            playerController.state,
            playerController.positionState,
            sleepTimerController.state,
            minimalQuickFilterEnabled,
            suggestionPlaylistTrackIds,
        ) { structural, position, sleepTimer, minimalQuickFilter, suggestionIds ->
            playerUiState(
                structural.copy(positionMs = position.positionMs),
                sleepTimer,
                minimalQuickFilter,
                suggestionIds,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlayerUiState(),
        )

    val screenState: StateFlow<PlayerUiState> =
        combine(
            playerController.state,
            sleepTimerController.state,
            minimalQuickFilterEnabled,
            suggestionPlaylistTrackIds,
        ) { playback, sleepTimer, minimalQuickFilter, suggestionIds ->
            playerUiState(playback, sleepTimer, minimalQuickFilter, suggestionIds)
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
        suggestionIds: Set<String>,
    ): PlayerUiState {
        val suggestion = playback.suggestionPlaylist
        val suggestionTrackId = playback.currentSong?.let(::youtubeVideoIdOf)
            ?.takeIf { id -> suggestion?.trackIds?.contains(id) == true }
        return PlayerUiState(
            playback = playback,
            sleepTimer = sleepTimer,
            isLiked = playback.currentSong?.id?.let { it in playback.favoriteSongIds } ?: false,
            minimalQuickFilterEnabled = minimalQuickFilterEnabled,
            suggestionAdd = if (suggestion != null && suggestionTrackId != null) {
                SuggestionAdd(
                    playlistName = suggestion.playlistName,
                    added = suggestionTrackId in suggestionIds,
                )
            } else {
                null
            },
        )
    }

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

    fun retryCurrent() {
        recordAction("retry")
        playerController.retryCurrent()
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

    internal fun youtubeVideoIdOf(song: Song): String? {
        val url = song.streamSourceUrl ?: song.sourceUri
        Regex("""(?:[?&]v=|/shorts/|youtu\.be/)([A-Za-z0-9_-]{11})""").find(url)
            ?.groupValues
            ?.getOrNull(1)
            ?.let { return it }
        return url.takeIf { value ->
            value.length == 11 && value.all { it.isLetterOrDigit() || it == '-' || it == '_' }
        }
    }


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
        val suggestion = state.suggestionPlaylist
        val suggestionTrackId = youtubeVideoIdOf(song)
        if (suggestion != null && suggestionTrackId != null && suggestionTrackId in suggestion.trackIds) {
            toggleSuggestion(suggestion, song, suggestionTrackId)
            return
        }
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
            delay(LIKE_DOWNLOAD_SETTLE_MS)
            streamSongDownloader.downloadForLike(song).message(song.title)?.let(_downloadMessages::tryEmit)
        }
        likeDownloadJobs[song.id] = job
        job.invokeOnCompletion { likeDownloadJobs.remove(song.id, job) }
    }

    /** The rail playlist either takes the current song in or gives it back, never the favourites list. */
    private fun toggleSuggestion(playlist: SuggestionPlaylist, song: Song, trackId: String) {
        recordAction("suggestionToggle")
        viewModelScope.launch {
            val stored = playlistRepository.observeResolvedOnlineTracks(playlist.playlistId).first()
            if (stored.any { it.sourceId == trackId }) {
                playlistRepository.clearResolvedOnlineTracks(playlist.playlistId)
                playlistRepository.addResolvedOnlineTracks(
                    playlist.playlistId,
                    stored.filterNot { it.sourceId == trackId },
                )
                return@launch
            }
            playlistRepository.addResolvedOnlineTracks(
                playlist.playlistId,
                listOf(
                    RemoteTrack(
                        sourceId = trackId,
                        sourceUrl = song.streamSourceUrl ?: "https://www.youtube.com/watch?v=$trackId",
                        title = song.title,
                        artist = song.artist.takeIf { it.isNotBlank() },
                        durationMs = song.durationMs,
                        thumbnailUrl = song.artworkUri,
                        backend = song.streamSourceBackend ?: StreamSource.NEWPIPE,
                    ),
                ),
            )
        }
    }

    fun downloadCurrentSong() {
        val song = playerController.state.value.currentSong ?: return
        if (!streamSongDownloader.canDownload(song)) return
        viewModelScope.launch {
            streamSongDownloader.download(song).message(song.title)?.let(_downloadMessages::tryEmit)
        }
    }

    fun onSleepTimerOpened() {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        telemetryRepository.record("sleepTimer", "openHour:%02d".format(hour))
        viewModelScope.launch { refreshSleepTimerHint() }
    }

    private suspend fun refreshSleepTimerHint() {
        val since = System.currentTimeMillis() - SLEEP_TIMER_HINT_WINDOW_MS
        _sleepTimerHintMinutes.value = runCatching {
            telemetryRepository.totalsSince(since, setOf("sleepTimer"))
                .filter { it.key.startsWith("minutes:") }
                .maxByOrNull { it.count }
                ?.takeIf { it.count >= SLEEP_TIMER_HINT_MIN_STARTS }
                ?.key
                ?.removePrefix("minutes:")
                ?.toIntOrNull()
        }.getOrNull()
    }

    private fun recordSleepTimerGenre() {
        val genre = playerController.state.value.currentSong?.genres?.firstOrNull() ?: "Unknown"
        telemetryRepository.record("sleepTimer", "genre:$genre")
        telemetryRepository.record("sleepTimer", "startHour:%02d".format(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)))
    }

    fun startSleepTimer(durationMs: Long) {
        recordSleepTimerGenre()
        telemetryRepository.record("sleepTimer", "minutes:${durationMs / 60_000L}")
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

    fun pauseSleepTimer() = sleepTimerController.pause()

    fun resumeSleepTimer() = sleepTimerController.resume()

    fun cancelSleepTimer() {
        telemetryRepository.record("sleepTimer", "cancel")
        sleepTimerController.cancel()
    }

    private companion object {
        const val LIKE_DOWNLOAD_SETTLE_MS = 1_500L
        const val SLEEP_TIMER_HINT_WINDOW_MS = 90L * 24 * 60 * 60 * 1000
        const val SLEEP_TIMER_HINT_MIN_STARTS = 3L
    }
}

class BeatGrid(val songId: Long, val bpm: Double, val anchorsMs: LongArray)
