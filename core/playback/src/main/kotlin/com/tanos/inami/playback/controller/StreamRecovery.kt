package com.tanos.inami.playback.controller

import android.os.Handler
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.expiryFromUrl
import com.tanos.inami.playback.SmartShuffleFallbackPolicy
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.PendingStreamDataSource

/** Keeps music going when a song breaks while it plays: tries again, asks for a new address, or moves on. */
@UnstableApi
internal class StreamRecovery(
    private val session: PlayerSession,
    private val streams: StreamLoader,
    private val remoteSongs: RemoteSongs,
    private val unplayable: UnplayableSongs,
    private val standIn: SmartShuffleStandIn,
    private val streamingRepository: StreamingRepository,
    private val mainHandler: Handler,
) {
    private var recoveringMediaId: String? = null
    private val budget = RecoveryBudget()
    private var healthySinceMs = 0L
    private var refreshedMediaId: String? = null
    private var refreshedAtMs = 0L
    private var peerFailoverMediaId: String? = null

    fun onPlaybackStateChecked(player: Player) {
        if (player.playbackState == Player.STATE_READY) {
            recoveringMediaId = null
            unplayable.consecutiveSkips = 0
            if (healthySinceMs == 0L) healthySinceMs = SystemClock.elapsedRealtime()
        } else {
            healthySinceMs = 0L
        }
    }

    fun onSongChanged(mediaId: String?) {
        if (mediaId != peerFailoverMediaId) peerFailoverMediaId = null
        if (mediaId != recoveringMediaId) recoveringMediaId = null
        budget.forgetUnless(mediaId)
    }

    fun forgetSong() {
        recoveringMediaId = null
        budget.reset()
    }

    /** Media3 reports no error for a song without a decoder (Dolby AC-4 on many phones): it plays it as silence. */
    fun onTracksChanged(tracks: Tracks) {
        val format = tracks.undecodableAudio() ?: return
        val player = session.controller ?: return
        val mediaId = player.currentMediaItem?.mediaId
        onPlayerError(
            PlaybackException(
                "No decoder for ${format.sampleMimeType}",
                null,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            ),
        )
        val stillCurrent = player.currentMediaItem?.mediaId == mediaId
        if (stillCurrent && session.state.value.playbackError != null) player.stop()
    }

    fun onPlayerError(error: PlaybackException) {
        val liveController = session.controller
        val mediaItem = liveController?.currentMediaItem
        if (liveController != null && mediaItem != null && MediaItemMapper.isPendingStream(mediaItem) &&
            PendingStreamDataSource.isPendingFailure(error)
        ) {
            val index = liveController.currentMediaItemIndex
            mainHandler.post { streams.startPending(mediaItem, index) }
            return
        }
        if (mediaItem != null && MediaItemMapper.isPeerStream(mediaItem) && peerFailoverMediaId != mediaItem.mediaId) {
            peerFailoverMediaId = mediaItem.mediaId
            MediaItemMapper.streamSourceUrlOf(mediaItem)?.let(streamingRepository::peerStreamFailed)
            Log.i(TAG, "Soulseek peer stream broke for ${mediaItem.mediaId}; continuing from the catalog")
            streams.reloadCurrent()
            return
        }
        // A Soulseek song was picked by hand and its controller explains the failure: no fallback, skip or
        // re-resolve may replace it, and its reason must not be overwritten by the loopback's HTTP status.
        if (mediaItem != null && MediaItemMapper.streamBackendOf(mediaItem) == StreamSource.SOULSEEK.name) {
            if (session.state.value.playbackError == null) {
                session.state.value = session.state.value.copy(playbackError = error.userFacingMessage(), playbackNotice = null)
            }
            return
        }
        if (liveController == null || mediaItem == null) {
            showError(error)
            return
        }
        val mediaId = mediaItem.mediaId
        localSongId(mediaItem)?.takeIf { it == standIn.insertedSongId }?.let { failedId ->
            standIn.rejectInserted(failedId)
        }
        if (mediaId != recoveringMediaId && MediaItemMapper.sourceOf(mediaItem) == SongSource.REMOTE &&
            session.pendingStreamMediaId != mediaId) {
            recoveringMediaId = mediaId
            remoteSongs.reloadCurrent()
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val playedWellMs = if (healthySinceMs == 0L) 0L else nowMs - healthySinceMs
        val limit = if (MediaItemMapper.streamBackendOf(mediaItem) == StreamSource.SOUNDCLOUD.name) {
            MAX_SOUNDCLOUD_RECOVERIES
        } else {
            MAX_STREAM_RECOVERIES
        }
        if (needsNewAddress(error) && budget.take(mediaId, limit, playedWellMs, nowMs)) {
            streams.reloadCurrent()
            return
        }
        // Only now is it a failure to show: until here another source could still take over.
        showError(error)
        if (unplayable.skip(liveController, mediaItem)) return
        standIn.replaceFailed(
            player = liveController,
            failedIndex = liveController.currentMediaItemIndex,
            failedItem = mediaItem,
            failureKind = SmartShuffleFallbackPolicy.classifyPlaybackError(error.errorCode),
        )
        unplayable.settle(liveController)
    }

    private fun showError(error: PlaybackException) {
        session.state.value = session.state.value.copy(playbackError = error.userFacingMessage())
    }

    fun retryCurrent() = session.whenConnected {
        session.state.value = session.state.value.copy(playbackError = null)
        val current = it.currentMediaItem
        // Another device's song always goes back through its resolver; its pending URI is never playable itself.
        if (current != null && MediaItemMapper.sourceOf(current) == SongSource.REMOTE) {
            recoveringMediaId = null
            session.pendingStreamMediaId = current.mediaId
            it.playWhenReady = true
            remoteSongs.resolve(it.currentMediaItemIndex, current, it.currentPosition.coerceAtLeast(0L), playAfter = true)
            return@whenConnected
        }
        // A failed stream's URL is what failed: retrying asks for a new one instead of replaying the refused one.
        // Songs from the user's own server or Taildrive have only the one address, so that is tried again.
        if (it.playerError != null && current != null && MediaItemMapper.sourceOf(current) == SongSource.STREAM &&
            !MediaItemMapper.isOwnNetwork(current)
        ) {
            recoveringMediaId = null
            budget.reset()
            streams.reloadCurrent()
            return@whenConnected
        }
        it.prepare()
        it.play()
    }

    /**
     * A signed stream URL dies before a long song ends. Refreshing shortly before it expires keeps the player on a
     * live URL instead of waiting for the 403 that would stop the song.
     */
    fun refreshBeforeExpiry(player: Player) {
        if (streams.isLoading) return
        val item = player.currentMediaItem ?: return
        if (MediaItemMapper.sourceOf(item) != SongSource.STREAM) return
        val uri = item.localConfiguration?.uri?.toString() ?: return
        val expiresAt = expiryFromUrl(uri) ?: return
        val remaining = expiresAt - System.currentTimeMillis()
        if (remaining !in 1..STREAM_REFRESH_AHEAD_MS) return
        val now = SystemClock.elapsedRealtime()
        if (item.mediaId == refreshedMediaId && now - refreshedAtMs < STREAM_REFRESH_RETRY_MS) return
        refreshedMediaId = item.mediaId
        refreshedAtMs = now
        streams.reloadCurrent()
    }

    private fun needsNewAddress(error: PlaybackException): Boolean {
        val current = session.controller?.currentMediaItem ?: return false
        if (MediaItemMapper.sourceOf(current) != SongSource.STREAM || MediaItemMapper.isOwnNetwork(current)) return false
        if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) return true
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                val code = cause.responseCode
                if (code == 403 || code == 401 || code == 410) return true
            }
            cause = cause.cause
        }
        return false
    }

    private companion object {
        const val TAG = "PlayerController"

        /** One per source: the YouTube client, NewPipe and yt-dlp. */
        const val MAX_STREAM_RECOVERIES = 3
        const val MAX_SOUNDCLOUD_RECOVERIES = 12
        const val STREAM_REFRESH_AHEAD_MS = 90_000L
        const val STREAM_REFRESH_RETRY_MS = 60_000L
    }
}

/** The song's audio format when it has audio but nothing on this phone can decode any of it. */
@UnstableApi
internal fun Tracks.undecodableAudio(): Format? {
    val audio = groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    if (audio.isEmpty() || audio.any { it.isSupported(true) }) return null
    return audio.first().getTrackFormat(0)
}
