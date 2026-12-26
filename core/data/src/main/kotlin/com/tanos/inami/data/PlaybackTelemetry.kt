package com.tanos.inami.data

import com.tanos.inami.common.diagnostics.FakeLibrary
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.LastFmPreferences
import com.tanos.inami.model.PlayEvent
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Scrobble
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.isUnknownArtistName
import com.tanos.inami.model.onlineSongId
import com.tanos.inami.model.onlineTrackKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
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
    private val loveSync: Provider<com.tanos.inami.data.scrobble.LastFmLoveSync>,
    private val streamedPlays: Provider<StreamedPlaysRepository>,
    private val musicServers: Provider<MusicServerRepository>,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {

    private class Tracking(
        var song: Song,
        val startedAtSec: Long,
        var lastPositionMs: Long,
        var listenedMs: Long = 0L,
        var durationMs: Long = song.durationMs.coerceAtLeast(0L),
        var nowPlayingSent: Boolean = false,
        var pausedSinceMs: Long = 0L,
        var recorded: Boolean = false,
        var scrobbled: Boolean = false,
        var playStarted: Boolean = false,
    )

    private var tracking: Tracking? = null
    private var reports: CoroutineScope? = null

    fun attach(scope: CoroutineScope) {
        reports = scope
        loveSync.get().attach(scope)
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
                    playbackError = state.playbackError,
                    shuffleEnabled = state.shuffleEnabled,
                    repeatMode = state.repeatMode,
                    lastFmEnabled = settings.scrobblingEnabled && settings.networking.lastFmTrackingEnabled,
                    online = !settings.networking.isOffline,
                    scrobbleRules = settings.lastFm,
                )
            }
                .distinctUntilChanged()
                .collect { snapshot -> onSnapshot(scope, snapshot) }
        }
        scope.launch(ioDispatcher) {
            settingsRepository.observeSettings()
                .map { it.scrobblingEnabled && it.networking.lastFmTrackingEnabled && !it.networking.isOffline }
                .distinctUntilChanged()
                .filter { it }
                .collect {
                    val result = runCatching { lastFmRepository.get().flushPendingScrobbles() }.getOrNull()
                    val sent = if (result is InamiResult.Success) result.data else 0
                    if (sent > 0) telemetryRepository.get().record("lastFm", "queueFlushed", sent.toLong())
                }
        }
    }

    private data class Snapshot(
        val song: Song?,
        val positionMs: Long,
        val durationMs: Long,
        val isPlaying: Boolean,
        val isBuffering: Boolean,
        val playbackError: String?,
        val shuffleEnabled: Boolean,
        val repeatMode: RepeatMode,
        /** Scrobbles are wanted; in offline mode they wait in the queue instead of being sent. */
        val lastFmEnabled: Boolean,
        val online: Boolean,
        val scrobbleRules: LastFmPreferences,
    )

    private var bufferingSinceMs = 0L
    private var bufferingAtSongStart = false
    private var bufferingSource: String? = null
    private var lastError: String? = null
    private var lastModes: Pair<Boolean, RepeatMode>? = null

    private suspend fun onSnapshot(scope: CoroutineScope, snapshot: Snapshot) {
        recordStateChanges(snapshot)
        recordWait(snapshot)

        val song = snapshot.song
        val current = tracking
        if (current != null && current.song.id != song?.id) {
            flush(current, snapshot)
            tracking = null
        }
        if (song == null) return

        var active = tracking
        // Back at the start after a play was counted: repeat-one or a replay is a new listen.
        if (active != null && active.recorded && snapshot.positionMs < RestartWindowMs && active.lastPositionMs > snapshot.positionMs + RestartWindowMs) {
            tracking = null
            active = null
        }
        if (active == null) {
            active = Tracking(song = song, startedAtSec = nowSec(), lastPositionMs = snapshot.positionMs)
            tracking = active
        } else if (active.song != song) {
            // A streamed song is identified while it plays; the scrobble and "now playing" carry the clean names.
            val renamed = active.song.title != song.title || active.song.artist != song.artist
            active.song = song
            if (renamed && !active.scrobbled) active.nowPlayingSent = false
        }

        // Counted once audio actually plays: a restored queue, or items skipped past while loading, never started.
        if (!active.playStarted && snapshot.isPlaying && !snapshot.isBuffering) {
            active.playStarted = true
            telemetryRepository.get().record("songStart", "source:${song.source.name}")
        }

        val delta = snapshot.positionMs - active.lastPositionMs
        if (snapshot.isPlaying && !snapshot.isBuffering && delta in 1..MaxTickMs) {
            active.listenedMs += delta
        }
        active.lastPositionMs = snapshot.positionMs
        active.durationMs = max(active.durationMs, snapshot.durationMs)

        // A long pause ends the "now playing" status on Last.fm; resuming should announce it again.
        if (!snapshot.isPlaying) {
            if (active.pausedSinceMs == 0L) active.pausedSinceMs = System.currentTimeMillis()
        } else {
            if (active.pausedSinceMs != 0L && System.currentTimeMillis() - active.pausedSinceMs > NowPlayingRefreshMs) {
                active.nowPlayingSent = false
            }
            active.pausedSinceMs = 0L
        }

        if (snapshot.lastFmEnabled && snapshot.online && !active.nowPlayingSent && snapshot.isPlaying && !snapshot.isBuffering && isScrobblable(song)) {
            active.nowPlayingSent = true
            val announced = active
            scope.launch(ioDispatcher) {
                val result = runCatching { lastFmRepository.get().updateNowPlaying(song.toScrobble(announced.startedAtSec, announced.durationMs)) }
                recordLastFm("nowPlaying", result)
            }
        }

        if (!active.recorded && passedThreshold(active.listenedMs, durationOf(song, snapshot.durationMs))) {
            flush(active, snapshot)
        } else if (active.recorded) {
            scrobbleIfDue(active, snapshot)
        }
    }

    /**
     * Loading a new song and stalling mid-song are different waits; both are counted only once they end
     * and only when long enough to notice, so instant local loads add nothing.
     */
    private fun recordWait(snapshot: Snapshot) {
        if (snapshot.isBuffering && bufferingSinceMs == 0L) {
            bufferingSinceMs = System.currentTimeMillis()
            val current = tracking
            bufferingAtSongStart = snapshot.positionMs < SONG_START_WINDOW_MS &&
                (current == null || current.song.id != snapshot.song?.id || current.listenedMs < SONG_START_WINDOW_MS)
            bufferingSource = snapshot.song?.source?.name
        } else if (!snapshot.isBuffering && bufferingSinceMs != 0L) {
            val waitedMs = System.currentTimeMillis() - bufferingSinceMs
            bufferingSinceMs = 0L
            if (waitedMs < MIN_NOTICEABLE_WAIT_MS) return
            // Song loads are split by source: slow online starts are what adaptive preloading reacts to.
            val suffix = if (bufferingAtSongStart) ":${bufferingSource ?: "UNKNOWN"}" else ""
            val kind = if (bufferingAtSongStart) "load" else "buffer"
            telemetryRepository.get().record("wait", "${kind}Count$suffix")
            telemetryRepository.get().recordDuration("wait", "${kind}Ms$suffix", waitedMs)
        }
    }

    private suspend fun flush(track: Tracking, snapshot: Snapshot) {
        if (track.recorded) {
            scrobbleIfDue(track, snapshot)
            return
        }
        val playedMs = track.listenedMs
        if (playedMs <= 0L) return
        val duration = durationOf(track.song, track.durationMs)
        val completed = passedThreshold(playedMs, duration)
        track.recorded = true

        telemetryRepository.get().apply {
            val startedAt = Instant.ofEpochSecond(track.startedAtSec).atZone(ZoneId.systemDefault())
            recordDuration("listen", "totalMs", playedMs)
            recordDuration("listen", "source:${track.song.source.name}", playedMs)
            recordDuration("listenHour", "%02d".format(startedAt.hour), playedMs)
            recordDuration("listenDay", startedAt.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), playedMs)
        }
        if (completed) {
            telemetryRepository.get().record("fullPlay", "song:${track.song.id}")
        } else if (playedMs < SKIP_DISLIKE_MS) {
            telemetryRepository.get().record("skip15", "song:${track.song.id}")
        }

        if (completed && track.song.source == SongSource.STREAM && !TaildriveUris.isTaildrive(track.song.sourceUri)) {
            runCatching { streamedPlays.get().record(track.song, track.startedAtSec) }
        }
        val serverSong = (track.song.streamSourceUrl ?: track.song.sourceUri).takeIf(MusicServerUris::isServer)
        if (completed && serverSong != null) {
            // On its own: a server that doesn't answer must not hold up the statistics below.
            reports?.launch(ioDispatcher) { musicServers.get().reportPlayed(serverSong, track.startedAtSec) }
        }
        runCatching { playStatsRepository.get().record(playEventFor(track.song, track.startedAtSec, playedMs, completed)) }
        scrobbleIfDue(track, snapshot)
    }

    /** Errors and shuffle/repeat changes from any source (player, notification, headset), not the initial state. */
    private fun recordStateChanges(snapshot: Snapshot) {
        val error = snapshot.playbackError
        if (error != null && error != lastError) {
            telemetryRepository.get().record("playbackError", error.take(MAX_ERROR_KEY_LENGTH))
        }
        lastError = error
        val modes = snapshot.shuffleEnabled to snapshot.repeatMode
        val previous = lastModes
        if (previous != null && previous != modes) {
            if (previous.first != modes.first) {
                telemetryRepository.get().record("playerMode", if (modes.first) "shuffleOn" else "shuffleOff")
            }
            if (previous.second != modes.second) {
                telemetryRepository.get().record("playerMode", "repeat:${modes.second.name}")
            }
        }
        lastModes = modes
    }

    /**
     * Streamed songs have no library row; their plays are kept under the same off-library id history picks use, so
     * auto playlists and Rediscover see them by date like any other play.
     */
    private fun playEventFor(song: Song, playedAtSec: Long, playedMs: Long, completed: Boolean): PlayEvent {
        val streamUrl = song.streamSourceUrl?.takeIf(String::isNotBlank) ?: song.sourceUri.takeIf { it.startsWith("http") }
        if (song.source != SongSource.STREAM || TaildriveUris.isTaildrive(song.sourceUri) || streamUrl == null ||
            song.title.isBlank()
        ) {
            return PlayEvent(songId = song.id, playedAtSec = playedAtSec, msPlayed = playedMs, completed = completed)
        }
        return PlayEvent(
            songId = onlineSongId(onlineTrackKey(song.title, song.artist)),
            playedAtSec = playedAtSec,
            msPlayed = playedMs,
            completed = completed,
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs.takeIf { it > 0L },
            sourceUrl = streamUrl,
        )
    }

    /** Scrobbles follow the user's own rule, independent of when a play counts for local statistics. */
    private suspend fun scrobbleIfDue(track: Tracking, snapshot: Snapshot) {
        if (track.scrobbled || !snapshot.lastFmEnabled || !isScrobblable(track.song)) return
        val target = snapshot.scrobbleRules.scrobbleTargetMs(durationOf(track.song, track.durationMs)) ?: return
        if (track.listenedMs < target) return
        track.scrobbled = true
        val result = runCatching { lastFmRepository.get().scrobble(track.song.toScrobble(track.startedAtSec, track.durationMs)) }
        if (!snapshot.online) telemetryRepository.get().record("lastFm", "scrobble:queued") else recordLastFm("scrobble", result)
    }

    private fun recordLastFm(action: String, result: kotlin.Result<InamiResult<*>>) {
        val outcome = when (result.getOrNull()) {
            is InamiResult.Success -> "ok"
            null -> "crash"
            else -> "error"
        }
        telemetryRepository.get().record("lastFm", "$action:$outcome")
    }

    private fun isScrobblable(song: Song): Boolean =
        song.title.isNotBlank() && song.artist.isNotBlank() && !song.artist.isUnknownArtistName() &&
            (song.durationMs <= 0L || song.durationMs >= MIN_THRESHOLD_MS) && song.source != SongSource.REMOTE &&
            !FakeLibrary.isFake(song.sourceUri)

    private fun durationOf(song: Song, fallbackMs: Long): Long =
        if (song.durationMs > 0L) song.durationMs else max(fallbackMs, 0L)

    /** Last.fm threshold: half the track or four minutes, whichever comes first (never below 30 s). */
    private fun passedThreshold(playedMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0L) return playedMs >= FOUR_MINUTES_MS
        val half = durationMs / 2
        val cap = min(half, FOUR_MINUTES_MS)
        val target = max(cap, min(durationMs, MIN_THRESHOLD_MS))
        return playedMs >= target
    }

    private fun Song.toScrobble(startedAtSec: Long, observedDurationMs: Long): Scrobble = Scrobble(
        track = title,
        artist = artist,
        album = album.takeUnless { it.isBlank() || it.equals("<unknown>", ignoreCase = true) || it.equals("Unknown Album", ignoreCase = true) },
        durationSec = (durationOf(this, observedDurationMs) / 1000L).toInt().takeIf { it > 0 },
        timestampSec = startedAtSec,
    )

    private fun nowSec(): Long = System.currentTimeMillis() / 1000L

    private companion object {
        const val FOUR_MINUTES_MS = 4 * 60 * 1000L
        const val MIN_THRESHOLD_MS = 30 * 1000L
        const val SKIP_DISLIKE_MS = 15_000L
        const val MaxTickMs = 3_000L
        const val RestartWindowMs = 5_000L
        const val SONG_START_WINDOW_MS = 2_000L
        const val MIN_NOTICEABLE_WAIT_MS = 300L
        const val NowPlayingRefreshMs = 5 * 60 * 1000L
        const val MAX_ERROR_KEY_LENGTH = 80
    }
}
