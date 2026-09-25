package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.PlayerController
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.cache.RemotePlayReportEntity
import com.tanos.inami.remote.protocol.RemoteEntityType
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemotePlayReport
import com.tanos.inami.remote.transport.RemoteResult
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Sends plays of the other device's songs back to it (D8), so its history and statistics include what was
 * played here. A play counts like a local one: half the song or four minutes, for songs of 30 s or more; a
 * skip after 3 s is reported as not completed. Reports wait in a bounded queue in the Remote cache while the
 * device is away, also across restarts.
 */
class RemotePlayReporter(
    private val context: RemoteBackendContext,
    player: PlayerController,
    private val enabled: () -> Boolean,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long,
    private val newEventId: () -> String = { Random.nextBytes(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') } },
    private val retryIntervalMs: Long = 60_000L,
) {
    private class Listening(val songId: Long, val startedAtMs: Long, val carriedPositionMs: Long) {
        var maxPositionMs = 0L
        var reported = false
        var positionFresh = false
    }

    /** One sender at a time, so reports reach the other device in order. */
    private val sending = Mutex()
    private var listening: Listening? = null

    init {
        scope.launch {
            combine(player.state, player.positionState.map { it.positionMs }.distinctUntilChanged()) { state, position -> state to position }
                .collect { (state, positionMs) ->
                    val song = state.currentSong?.takeIf { it.source == SongSource.REMOTE }
                    val current = listening
                    if (song?.id != current?.songId) {
                        current?.let { finish(it) }
                        // The position may still be the previous song's until the player reports a new one.
                        listening = song?.let { Listening(it.id, clockMs(), carriedPositionMs = positionMs) }
                    }
                    val active = listening ?: return@collect
                    if (!active.positionFresh && positionMs == active.carriedPositionMs) return@collect
                    active.positionFresh = true
                    active.maxPositionMs = maxOf(active.maxPositionMs, positionMs)
                    val duration = state.durationMs.takeIf { it > 0 } ?: song?.durationMs ?: 0L
                    if (!active.reported && duration >= MIN_COUNTED_MS && active.maxPositionMs >= minOf(duration / 2, FULL_PLAY_MS)) {
                        active.reported = true
                        report(active, completed = true)
                    }
                }
        }
        scope.launch {
            while (isActive) {
                delay(retryIntervalMs)
                flush()
            }
        }
    }

    /** Reports waiting to be sent, oldest first. */
    suspend fun pendingReports(): List<RemotePlayReport> =
        context.cache.dao.playReports(context.deviceId, MAX_PENDING).map { it.toReport() }

    fun close() {
        listening?.let { value -> scope.launch { finish(value) } }
        listening = null
    }

    private suspend fun finish(value: Listening) {
        if (!value.reported && value.maxPositionMs >= MIN_PLAYED_MS) {
            value.reported = true
            report(value, completed = false)
        }
    }

    private suspend fun report(value: Listening, completed: Boolean) {
        if (!enabled()) return
        val hostSongId = context.remoteId(RemoteEntityType.SONG, value.songId) ?: return
        context.cache.dao.queuePlayReport(RemotePlayReportEntity(context.deviceId, newEventId(), hostSongId,
            value.startedAtMs, value.maxPositionMs, completed), keep = MAX_PENDING)
        flush()
    }

    /** Sends queued reports in order, including ones left from an earlier run; a failure keeps the rest for the next try. */
    suspend fun flush() {
        sending.withLock {
            while (context.isConnected) {
                val next = context.cache.dao.playReports(context.deviceId, 1).firstOrNull() ?: return
                val result = context.transport.reportPlay(next.toReport())
                // Offline or busy: try again later. Refused (no permission, unknown song): drop it.
                if (result is RemoteResult.Failure && result.code in TRANSIENT) return
                context.cache.dao.deletePlayReport(context.deviceId, next.eventId)
            }
        }
    }

    private fun RemotePlayReportEntity.toReport() = RemotePlayReport(eventId, songId, startedAtMs, playedMs, completed)

    companion object {
        const val MAX_PENDING = 500
        private val TRANSIENT = setOf(RemoteErrorCode.HOST_OFFLINE, RemoteErrorCode.SERVER_BUSY, RemoteErrorCode.RATE_LIMITED,
            RemoteErrorCode.INTERNAL_ERROR, RemoteErrorCode.AUTH_REQUIRED, RemoteErrorCode.HOST_STOPPED)
        private const val MIN_COUNTED_MS = 30_000L
        private const val FULL_PLAY_MS = 240_000L
        private const val MIN_PLAYED_MS = 3_000L
    }
}
