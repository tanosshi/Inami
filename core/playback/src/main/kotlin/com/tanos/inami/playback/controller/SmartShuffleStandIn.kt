package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SmartShuffleFallbackRequest
import com.tanos.inami.data.SmartShuffleFallbackResult
import com.tanos.inami.data.SmartShuffleHistoryItem
import com.tanos.inami.data.SmartShuffleQueueItem
import com.tanos.inami.data.SmartShuffleRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.isAiMusicBlock
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.SmartShuffleDiagnostics
import com.tanos.inami.playback.SmartShuffleFallbackDiagnostic
import com.tanos.inami.playback.SmartShuffleFallbackPolicy
import com.tanos.inami.playback.SmartShuffleFallbackSession
import com.tanos.inami.playback.SmartShuffleRemoteDisposition
import com.tanos.inami.playback.SmartShuffleRemoteFailureKind
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * While Smart Shuffle is on, an online song that can't load is replaced by a similar song from the library, so the
 * music doesn't stop.
 */
@UnstableApi
internal class SmartShuffleStandIn(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val peerStreams: PeerStreams,
    private val unplayable: UnplayableSongs,
    private val streamingRepository: StreamingRepository,
    private val smartShuffleRepository: SmartShuffleRepository,
    private val musicRepository: MusicRepository,
    private val defaultDispatcher: CoroutineDispatcher,
) {
    private val scope = session.scope
    private var prepareJob: Job? = null
    private var preparingMediaId: String? = null
    @Volatile private var reserved: ReservedSong? = null
    private val fallbackSession = SmartShuffleFallbackSession()
    private val unavailableSongIds = mutableSetOf<String>()
    private val history = ArrayDeque<SmartShuffleHistoryItem>()
    private var lastPlayedSeed: SmartShuffleQueueItem? = null

    /** The library song that now stands in for a failed one. */
    var insertedSongId: Long? = null

    /** The stand-in failed as well: never offer it again for this queue. */
    fun rejectInserted(failedId: Long) {
        fallbackSession.rejectLocal(failedId)
        insertedSongId = null
    }

    fun markAvailable(mediaId: String) {
        unavailableSongIds.remove(mediaId)
    }

    /** Gets the next online song ready before the current one ends, with a stand-in reserved in case it fails. */
    fun prepareNext(player: Player) {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET || nextIndex !in 0 until player.mediaItemCount) {
            reset()
            return
        }
        val remoteItem = player.getMediaItemAt(nextIndex)
        if (remoteItem.mediaId in unavailableSongIds) return
        if (
            !MediaItemMapper.isPendingStream(remoteItem) ||
            !SmartShuffleFallbackPolicy.shouldPrepare(
                durationMs = player.duration,
                positionMs = player.currentPosition,
                isPendingRemote = true,
            )
        ) {
            if (!MediaItemMapper.isPendingStream(remoteItem)) reset()
            return
        }
        if (
            preparingMediaId == remoteItem.mediaId &&
            prepareJob?.isActive == true
        ) {
            return
        }
        startPreparing(
            player = player,
            remoteItem = remoteItem,
            deadlineMs = SmartShuffleFallbackPolicy.readinessDeadlineMs(
                durationMs = player.duration,
                positionMs = player.currentPosition,
            ),
        )
    }

    /** Prepares the song that should play right now. False when it already failed here and needs a plain lookup. */
    fun prepareNow(player: Player, remoteItem: MediaItem): Boolean {
        if (remoteItem.mediaId in unavailableSongIds) return false
        if (
            preparingMediaId == remoteItem.mediaId &&
            prepareJob?.isActive == true
        ) {
            return true
        }
        startPreparing(
            player = player,
            remoteItem = remoteItem,
            deadlineMs = SmartShuffleFallbackPolicy.DEMANDED_REMOTE_TIMEOUT_MS,
        )
        return true
    }

    private fun startPreparing(
        player: Player,
        remoteItem: MediaItem,
        deadlineMs: Long,
    ) {
        reset()
        preparingMediaId = remoteItem.mediaId
        val fallbackRequest = standInRequest(player, remoteItem)
        val readinessStartedAtNs = System.nanoTime()
        val waitMs = if (peerStreams.isOn()) deadlineMs.coerceAtLeast(PEER_READY_BUDGET_MS) else deadlineMs
        prepareJob = scope.launch {
            try {
                val fallbackDeferred = async(defaultDispatcher) {
                    fallbackRequest?.let { reserveLocalSong(it, remoteItem.mediaId) }
                }
                val remoteDeferred = async {
                    val track = remoteItem.toRemoteTrack()
                    when {
                        track == null -> null
                        peerStreams.isOn() -> streamingRepository.preresolveToSpec(track)
                        else -> streamingRepository.prefetchToSpec(track)
                    }
                }
                var resolved = withTimeoutOrNull(waitMs) { remoteDeferred.await() }
                if (resolved.isAiMusicBlock()) {
                    fallbackDeferred.cancel()
                    unplayable.dropAiMusic(player, remoteItem)
                    return@launch
                }
                if (resolved !is InamiResult.Success && player.currentMediaItem?.mediaId == remoteItem.mediaId) {
                    remoteDeferred.cancel()
                    delay(SECOND_TRY_DELAY_MS)
                    val track = remoteItem.toRemoteTrack()
                    resolved = if (track == null) {
                        resolved
                    } else {
                        withTimeoutOrNull(waitMs) { streamingRepository.resolveToSpec(track = track, forceRefresh = true) }
                    }
                }
                when (resolved) {
                    is InamiResult.Success -> {
                        fallbackDeferred.cancel()
                        useResolvedSong(player, remoteItem, resolved.data)
                        fallbackSession.resolved(remoteItem.mediaId)
                        logAttempt(
                            request = fallbackRequest,
                            reason = "RESOLVED",
                            readinessStartedAtNs = readinessStartedAtNs,
                            reservation = null,
                        )
                    }
                    is InamiResult.Error -> {
                        val reservation = fallbackDeferred.await()
                        val failureKind = SmartShuffleFallbackPolicy.classifyResolverFailure(
                            httpStatus = resolved.throwable.httpStatusCode(),
                            timedOut = false,
                        )
                        logAttempt(
                            request = fallbackRequest,
                            reason = failureKind.name,
                            readinessStartedAtNs = readinessStartedAtNs,
                            reservation = reservation,
                        )
                        recoverWithReservation(
                            player = player,
                            failedItem = remoteItem,
                            reservation = reservation,
                            failureKind = failureKind,
                        )
                    }
                    null, InamiResult.Loading -> {
                        remoteDeferred.cancel()
                        val reservation = fallbackDeferred.await()
                        logAttempt(
                            request = fallbackRequest,
                            reason = "TIMEOUT",
                            readinessStartedAtNs = readinessStartedAtNs,
                            reservation = reservation,
                        )
                        recoverWithReservation(
                            player = player,
                            failedItem = remoteItem,
                            reservation = reservation,
                            failureKind = SmartShuffleRemoteFailureKind.TEMPORARY,
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } finally {
                if (preparingMediaId == remoteItem.mediaId) {
                    preparingMediaId = null
                    prepareJob = null
                    reserved = null
                }
            }
        }
    }

    private fun useResolvedSong(
        player: Player,
        expectedItem: MediaItem,
        resolvedSpec: MediaItemSpec,
    ) {
        // The playing entry first (a song can be queued twice); its index may have moved since the lookup began.
        val liveIndex = if (player.currentMediaItem?.mediaId == expectedItem.mediaId) {
            player.currentMediaItemIndex
        } else {
            player.indexOfMediaId(expectedItem.mediaId)
        }
        if (liveIndex == C.INDEX_UNSET) return
        if (player.getMediaItemAt(liveIndex).localConfiguration?.uri != expectedItem.localConfiguration?.uri) return
        val wasCurrent = liveIndex == player.currentMediaItemIndex
        val resolvedItem = MediaItemMapper.fromSpec(resolvedSpec)
        player.replaceMediaItem(liveIndex, resolvedItem)
        if (wasCurrent) {
            player.seekTo(liveIndex, 0L)
            player.prepare()
            player.play()
        }
        if (session.pendingStreamMediaId == expectedItem.mediaId) session.pendingStreamMediaId = null
        unavailableSongIds.remove(expectedItem.mediaId)
    }

    private fun standInRequest(
        player: Player,
        remoteItem: MediaItem,
    ): SmartShuffleFallbackRequest? {
        val primary = lastPlayedSeed
            ?: player.currentMediaItem?.let { current ->
                current.toSmartShuffleQueueItem(player.currentMediaItemIndex)
            }
            ?: return null
        val secondary = remoteItem.toSmartShuffleQueueItem(player.indexOfMediaId(remoteItem.mediaId))
            .takeIf { it.title.isNotBlank() || it.artists.isNotEmpty() }
        val nearbyLocalIds = (0 until player.mediaItemCount)
            .mapNotNull { index -> player.getMediaItemAt(index).mediaId.toLongOrNull() }
            .toSet()
        val queueId = (0 until player.mediaItemCount)
            .joinToString(separator = "|") { index -> player.getMediaItemAt(index).mediaId }
        return SmartShuffleFallbackRequest(
            primarySeed = primary,
            secondarySeed = secondary,
            recentHistory = history.toList(),
            nearbyLocalSongIds = nearbyLocalIds,
            rejectedLocalSongIds = fallbackSession.rejectedLocalSongIds(),
            queueGeneration = queueId.hashCode().toLong(),
            stableQueueId = queueId,
            seed = queueId.hashCode().toLong(),
        )
    }

    private fun MediaItem.titleOrSong(): String = mediaMetadata.title?.toString()?.takeIf(String::isNotBlank) ?: "the song"

    private fun SmartShuffleRemoteFailureKind.reason(): String = when (this) {
        SmartShuffleRemoteFailureKind.TEMPORARY -> "its sources didn't answer in time"
        SmartShuffleRemoteFailureKind.PERMANENT -> "every source refused it"
        SmartShuffleRemoteFailureKind.NOT_ELIGIBLE -> "it can't be streamed"
    }

    private suspend fun reserveLocalSong(
        initialRequest: SmartShuffleFallbackRequest,
        remoteMediaId: String,
    ): ReservedSong? {
        val startedAtNs = System.nanoTime()
        val rejected = initialRequest.rejectedLocalSongIds.toMutableSet()
        repeat(MAX_LOCAL_FALLBACK_ATTEMPTS) { attempt ->
            val result = smartShuffleRepository.selectLocalFallback(
                initialRequest.copy(
                    rejectedLocalSongIds = rejected,
                    seed = initialRequest.seed xor attempt.toLong(),
                ),
            )
            if (result !is SmartShuffleFallbackResult.Found) return null
            val song = musicRepository.getSong(result.localSongId)
            if (song != null && song.sourceUri.isNotBlank() && song.source == SongSource.LOCAL) {
                val reservation = ReservedSong(
                    remoteMediaId = remoteMediaId,
                    song = song,
                    selectionTimeMs = (System.nanoTime() - startedAtNs) / 1_000_000L,
                )
                reserved = reservation
                return reservation
            }
            rejected += result.localSongId
            fallbackSession.rejectLocal(result.localSongId)
        }
        return null
    }

    fun replaceFailed(
        player: Player,
        failedIndex: Int,
        failedItem: MediaItem,
        failureKind: SmartShuffleRemoteFailureKind,
    ) {
        if (
            failureKind == SmartShuffleRemoteFailureKind.NOT_ELIGIBLE ||
            !preferences.isSmartShuffling(player) ||
            MediaItemMapper.sourceOf(failedItem) != SongSource.STREAM ||
            failedIndex !in 0 until player.mediaItemCount
        ) {
            return
        }
        val existing = reserved
        if (existing?.remoteMediaId == failedItem.mediaId) {
            playStandIn(player, failedItem, existing, failureKind)
            return
        }
        if (prepareJob?.isActive == true) return
        val fallbackRequest = standInRequest(player, failedItem) ?: return
        val readinessStartedAtNs = System.nanoTime()
        preparingMediaId = failedItem.mediaId
        prepareJob = scope.launch {
            try {
                val reservation = withContext(defaultDispatcher) {
                    reserveLocalSong(fallbackRequest, failedItem.mediaId)
                }
                logAttempt(
                    request = fallbackRequest,
                    reason = failureKind.name,
                    readinessStartedAtNs = readinessStartedAtNs,
                    reservation = reservation,
                )
                recoverWithReservation(
                    player = player,
                    failedItem = failedItem,
                    reservation = reservation,
                    failureKind = failureKind,
                )
            } finally {
                if (preparingMediaId == failedItem.mediaId) {
                    preparingMediaId = null
                    prepareJob = null
                    reserved = null
                }
            }
        }
    }

    private fun logAttempt(
        request: SmartShuffleFallbackRequest?,
        reason: String,
        readinessStartedAtNs: Long,
        reservation: ReservedSong?,
    ) {
        SmartShuffleDiagnostics.recordFallback(
            SmartShuffleFallbackDiagnostic(
                queueGeneration = request?.queueGeneration ?: 0L,
                reason = reason,
                readinessDurationMs = (System.nanoTime() - readinessStartedAtNs) / 1_000_000L,
                localSelectionTimeMs = reservation?.selectionTimeMs ?: 0L,
                localAvailable = reservation != null,
            ),
        )
    }

    private fun recoverWithReservation(
        player: Player,
        failedItem: MediaItem,
        reservation: ReservedSong?,
        failureKind: SmartShuffleRemoteFailureKind,
    ) {
        if (reservation == null) {
            unavailableSongIds += failedItem.mediaId
            if (player.currentMediaItem?.mediaId == failedItem.mediaId) {
                if (session.pendingStreamMediaId == failedItem.mediaId) session.pendingStreamMediaId = null
                session.state.value = session.state.value.copy(
                    playbackError = "Stream URL refresh failed: no source could play \u201c${failedItem.titleOrSong()}\u201d " +
                        "after two tries (${failureKind.reason()}).",
                )
            }
            return
        }
        playStandIn(player, failedItem, reservation, failureKind)
    }

    private fun playStandIn(
        player: Player,
        failedItem: MediaItem,
        reservation: ReservedSong,
        failureKind: SmartShuffleRemoteFailureKind,
    ) {
        if (!preferences.isSmartShuffling(player) || reservation.remoteMediaId != failedItem.mediaId) return
        val failedIndex = player.indexOfMediaId(failedItem.mediaId)
        if (
            failedIndex == C.INDEX_UNSET ||
            failedIndex != player.currentMediaItemIndex && failedIndex != player.nextMediaItemIndex
        ) {
            return
        }
        val disposition = fallbackSession.disposition(failedItem.mediaId, failureKind)
        if (disposition == SmartShuffleRemoteDisposition.KEEP_NORMAL_HANDLING) return
        val fallbackItem = MediaItemMapper.fromSong(reservation.song)
        val replacingCurrent = failedIndex == player.currentMediaItemIndex
        player.replaceMediaItem(failedIndex, fallbackItem)
        if (disposition == SmartShuffleRemoteDisposition.DEFER_ONCE) {
            val insertionIndex = SmartShuffleFallbackPolicy.deferredInsertionIndex(
                failedIndex = failedIndex,
                queueSizeAfterReplacement = player.mediaItemCount,
            )
            player.addMediaItem(insertionIndex, failedItem)
        }
        session.pendingStreamMediaId = null
        insertedSongId = reservation.song.id
        session.state.value = session.state.value.copy(
            playbackError = null,
            playbackNotice = "\u201c${failedItem.titleOrSong()}\u201d couldn't stream (${failureKind.reason()}), " +
                "so Smart Shuffle played \u201c${reservation.song.title}\u201d from your library instead.",
        )
        if (replacingCurrent) {
            player.seekTo(failedIndex, 0L)
            player.prepare()
            player.play()
        }
    }

    fun rememberPlayed(item: MediaItem) {
        val index = session.controller?.indexOfMediaId(item.mediaId) ?: C.INDEX_UNSET
        val seed = item.toSmartShuffleQueueItem(index)
        val previous = lastPlayedSeed
        if (previous != null && previous.stableQueueId != seed.stableQueueId) {
            history.addLast(
                SmartShuffleHistoryItem(
                    localSongId = previous.localSongId,
                    stableQueueId = previous.stableQueueId,
                    primaryArtist = previous.artists.firstOrNull(),
                    album = previous.album,
                    emittedAtEpochMs = System.currentTimeMillis(),
                ),
            )
            while (history.size > MAX_SMART_SHUFFLE_HISTORY) {
                history.removeFirst()
            }
        }
        lastPlayedSeed = seed
    }

    fun reset(resetSession: Boolean = false) {
        prepareJob?.cancel()
        prepareJob = null
        preparingMediaId = null
        reserved = null
        if (resetSession) {
            fallbackSession.reset()
            unavailableSongIds.clear()
            history.clear()
            lastPlayedSeed = null
            insertedSongId = null
        }
    }

    private data class ReservedSong(
        val remoteMediaId: String,
        val song: Song,
        val selectionTimeMs: Long,
    )

    private companion object {
        const val PEER_READY_BUDGET_MS = 14_000L
        const val SECOND_TRY_DELAY_MS = 1_500L
        const val MAX_LOCAL_FALLBACK_ATTEMPTS = 4
        const val MAX_SMART_SHUFFLE_HISTORY = 100
    }
}
