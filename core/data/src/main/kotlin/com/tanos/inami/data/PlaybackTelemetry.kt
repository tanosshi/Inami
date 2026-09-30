package com.tanos.inami.data

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.PlayEvent
import com.tanos.inami.model.Scrobble
import com.tanos.inami.model.Song
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

@Singleton
class PlaybackTelemetry @Inject constructor(
    private val playerController: PlayerController,
    private val playStatsRepository: Provider<PlayStatsRepository>,
    private val lastFmRepository: Provider<LastFmRepository>,
    private val settingsRepository: SettingsRepository,
    private val telemetryRepository: Provider<TelemetryRepository>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {

    /** Per-track progress accumulator; reset whenever the current song id changes. */
    private data class Tracking(
        val song: Song,
        val startedAtSec: Long,
        var maxPositionMs: Long = 0L,
        var durationMs: Long = song.durationMs.coerceAtLeast(0L),
        var nowPlayingSent: Boolean = false,
        var recorded: Boolean = false,
    )

    private var tracking: Tracking? = null

    fun attach(scope: CoroutineScope) {
        scope.launch(ioDispatcher) {
            combine(
                playerController.state,
                playerController.positionState,
                settingsRepository.observeSettings(),
            ) { state, position, settings ->
                Snapshot(
                    song = state.currentSong,
                    positionMs = position.positionMs,
                    durationMs = state.durationMs,
                    isPlaying = state.isPlaying,
                    isBuffering = state.isBuffering,
                    lastFmEnabled = settings.scrobblingEnabled &&
                        settings.networking.lastFmTrackingEnabled &&
                        !settings.networking.offlineMode,
                )
            }
                .distinctUntilChanged()
                .collect { snapshot -> onSnapshot(scope, snapshot) }
        }
    }

    private data class Snapshot(
        val song: Song?,
        val positionMs: Long,
        val durationMs: Long,
        val isPlaying: Boolean,
        val isBuffering: Boolean,
        val lastFmEnabled: Boolean,
    )

    private var bufferingSinceMs = 0L

    private suspend fun onSnapshot(scope: CoroutineScope, snapshot: Snapshot) {
        // Telemetry: total time spent waiting on stream buffering.
        if (snapshot.isBuffering && bufferingSinceMs == 0L) {
            bufferingSinceMs = System.currentTimeMillis()
        } else if (!snapshot.isBuffering && bufferingSinceMs != 0L) {
            telemetryRepository.get().recordDuration("wait", "bufferMs", System.currentTimeMillis() - bufferingSinceMs)
            bufferingSinceMs = 0L
        }

        val current = tracking
        val song = snapshot.song

        if (current != null && current.song.id != song?.id) {
            flush(current, current.maxPositionMs, snapshot.lastFmEnabled)
            tracking = null
        }

        if (song == null) return

        val active = tracking ?: Tracking(song = song, startedAtSec = nowSec()).also { tracking = it }
        active.maxPositionMs = max(active.maxPositionMs, snapshot.positionMs)
        active.durationMs = max(active.durationMs, snapshot.durationMs)

        if (snapshot.lastFmEnabled && !active.nowPlayingSent && snapshot.isPlaying) {
            active.nowPlayingSent = true
            scope.launch(ioDispatcher) {
                runCatching { lastFmRepository.get().updateNowPlaying(song.toScrobble(active.startedAtSec)) }
            }
        }

        if (!active.recorded && passedThreshold(active.maxPositionMs, durationOf(song, snapshot.durationMs))) {
            flush(active, active.maxPositionMs, snapshot.lastFmEnabled)
        }
    }

    private suspend fun flush(track: Tracking, playedMs: Long, lastFmEnabled: Boolean) {
        if (track.recorded) return
        val duration = durationOf(track.song, track.durationMs)
        val completed = passedThreshold(playedMs, duration)
        if (playedMs <= 0L) return
        track.recorded = true

        // Local telemetry: quick skips read as dislikes, full plays as likes.
        telemetryRepository.get().recordDuration("listen", "totalMs", playedMs)
        if (completed) {
            telemetryRepository.get().record("fullPlay", "song:${track.song.id}")
        } else if (playedMs < SKIP_DISLIKE_MS) {
            telemetryRepository.get().record("skip15", "song:${track.song.id}")
        }

        runCatching {
            playStatsRepository.get().record(
                PlayEvent(
                    songId = track.song.id,
                    playedAtSec = track.startedAtSec,
                    msPlayed = playedMs,
                    completed = completed,
                ),
            )
        }
        if (completed && lastFmEnabled) {
            runCatching { lastFmRepository.get().scrobble(track.song.toScrobble(track.startedAtSec)) }
        }
    }

    private fun durationOf(song: Song, fallbackMs: Long): Long =
        if (song.durationMs > 0L) song.durationMs else max(fallbackMs, 0L)

    /** Last.fm threshold: half the track OR 4 minutes, whichever comes first (never below 30s). */
    private fun passedThreshold(playedMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        val half = durationMs / 2
        val cap = min(half, FOUR_MINUTES_MS)
        val target = max(cap, min(durationMs, MIN_THRESHOLD_MS))
        return playedMs >= target
    }

    private fun Song.toScrobble(startedAtSec: Long): Scrobble = Scrobble(
        track = title,
        artist = artist,
        album = album.takeIf { it.isNotBlank() },
        durationSec = (durationMs / 1000L).toInt().takeIf { it > 0 },
        timestampSec = startedAtSec,
    )

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L

    private companion object {
        const val FOUR_MINUTES_MS = 4 * 60 * 1000L
        const val MIN_THRESHOLD_MS = 30 * 1000L
        const val SKIP_DISLIKE_MS = 15_000L
    }
}
