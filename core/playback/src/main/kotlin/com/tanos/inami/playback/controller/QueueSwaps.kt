package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.playback.queue.MediaItemMapper

/** Swaps a queued song for a better version of itself without interrupting the music. */
@UnstableApi
internal class QueueSwaps(
    private val session: PlayerSession,
    private val streams: StreamLoader,
    private val peerStreams: PeerStreams,
) {
    private val waiting = HashMap<String, MediaItemSpec>()

    fun clear() = waiting.clear()

    fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec) {
        session.whenConnected { c ->
            val index = c.currentMediaItemIndex
                .takeIf { it in 0 until c.mediaItemCount }
                ?: session.state.value.currentIndex.takeIf { it in 0 until c.mediaItemCount }
                ?: return@whenConnected
            val current = c.currentMediaItem ?: c.getMediaItemAt(index)
            if (current.mediaId != mediaId) return@whenConnected
            if (MediaItemMapper.isPendingStream(current) && peerStreams.awaitingPeer(spec, keepPeer = true) !== spec) {
                if (!streams.isLoading(current.mediaId)) {
                    streams.load(index = index, item = current, positionMs = 0L, playAfter = true)
                }
                return@whenConnected
            }
            // The controller may have resolved and started this item itself while the caller was still
            val alreadyPlayable = !MediaItemMapper.isPendingStream(current) &&
                c.playbackState != Player.STATE_IDLE && c.playerError == null
            if (alreadyPlayable) {
                c.replaceMediaItem(index, MediaItemMapper.withPolishedMetadata(current, spec.title, spec.artist, spec.artworkUri))
                return@whenConnected
            }
            session.pendingStreamMediaId = null
            val positionMs = c.currentPosition.coerceAtLeast(0L)
            val wasPlaying = c.playWhenReady
            val newItem = MediaItemMapper.fromSpec(spec)
            if (index in 0 until c.mediaItemCount) {
                c.replaceMediaItem(index, newItem)
                c.seekTo(index, positionMs)
                c.prepare()
                if (wasPlaying) c.play()
            }
        }
    }

    fun replaceWhenSilent(mediaId: String, spec: MediaItemSpec) {
        session.whenConnected { c ->
            waiting[mediaId] = spec
            applyWaiting(c)
        }
    }

    fun applyWaiting(player: Player) {
        if (waiting.isEmpty()) return
        val pending = waiting.entries.iterator()
        while (pending.hasNext()) {
            val (mediaId, spec) = pending.next()
            val index = player.indexOfMediaId(mediaId)
            if (index == C.INDEX_UNSET) {
                pending.remove()
                continue
            }
            val isCurrent = index == player.currentMediaItemIndex
            val state = player.playbackState
            if (isCurrent && player.playWhenReady && state != Player.STATE_ENDED && state != Player.STATE_IDLE) continue
            pending.remove()
            val positionMs = player.currentPosition.coerceAtLeast(0L)
            player.replaceMediaItem(index, MediaItemMapper.fromSpec(spec))
            if (isCurrent && state != Player.STATE_ENDED) {
                player.seekTo(index, positionMs)
                player.prepare()
            }
        }
    }
}
