package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.tanos.inami.data.SongTrimRepository
import com.tanos.inami.model.SongTrim
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the queue in step with the trims: songs already queued get a changed trim, a seek can't leave the part that is
 * kept, and a trim made for one play goes when its song does.
 */
@UnstableApi
internal class TrimPlayback(
    private val player: ExoPlayer,
    private val trims: SongTrimRepository,
    private val crossfade: () -> CrossfadeController?,
) : Player.Listener {
    private var applied: Map<Long, SongTrim> = emptyMap()
    private var loopedFrom: Int? = null

    fun start(scope: CoroutineScope) {
        applied = trims.trims.value
        player.addListener(this)
        scope.launch {
            trims.trims.collect {
                // Swapping a song under a running fade would be heard.
                while (crossfade()?.isBusy == true) delay(CROSSFADE_POLL_MS)
                apply(trims.trims.value)
            }
        }
        scope.launch { trims.editing.collect { updateLoop() } }
    }

    fun isTrimmed(item: MediaItem): Boolean = trimOf(item) != null

    /** Where the current song starts, 0 when it isn't trimmed. */
    fun startOfCurrentMs(): Long {
        val start = player.currentMediaItem?.let(::trimOf)?.startMs ?: return 0L
        val duration = player.duration
        return if (duration == C.TIME_UNSET || start < duration) start else 0L
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        trims.endPlaysExcept(mediaItem?.let { MediaItemMapper.songIdOf(it.mediaId) })
        updateLoop()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return
        val start = startOfCurrentMs()
        if (newPosition.positionMs < start - SEEK_TOLERANCE_MS) player.seekTo(start)
    }

    private fun trimOf(item: MediaItem): SongTrim? = trims.trims.value[MediaItemMapper.songIdOf(item.mediaId)]

    /** The song being trimmed repeats, so its new end can be heard without the next song starting. */
    private fun updateLoop() {
        val editing = trims.editing.value
        val current = player.currentMediaItem?.let { MediaItemMapper.songIdOf(it.mediaId) }
        if (editing != null && editing == current) {
            if (loopedFrom == null) {
                loopedFrom = player.repeatMode
                player.repeatMode = Player.REPEAT_MODE_ONE
            }
        } else {
            loopedFrom?.let { if (player.repeatMode == Player.REPEAT_MODE_ONE) player.repeatMode = it }
            loopedFrom = null
        }
    }

    private fun apply(next: Map<Long, SongTrim>) {
        val before = applied
        applied = next
        val changed = (before.keys + next.keys).filterTo(HashSet()) { before[it] != next[it] }
        if (changed.isEmpty() || player.mediaItemCount == 0) return
        val order = player.shuffleOrder
        val current = player.currentMediaItemIndex
        var swapped = false
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            val songId = MediaItemMapper.songIdOf(item.mediaId)
            // A song still waiting for its stream gets the trim with its real source.
            if (songId !in changed || MediaItemMapper.isPendingStream(item)) continue
            val positionMs = if (index == current) positionAfter(songId, before[songId], next[songId]) else null
            // Not replaceMediaItem: that keeps the source when only the trim differs.
            player.addMediaItem(index + 1, item)
            // Moved to first: removing the current song would jump to whichever comes next in the shuffle order.
            if (positionMs != null) player.seekTo(index + 1, positionMs)
            player.removeMediaItem(index)
            swapped = true
        }
        if (!swapped) return
        player.setShuffleOrder(order)
        crossfade()?.onTrimsChanged()
    }

    /** While trimming, the edge that moved is what should be heard next. */
    private fun positionAfter(songId: Long, before: SongTrim?, after: SongTrim?): Long {
        val position = player.currentPosition.coerceAtLeast(0L)
        val start = after?.startMs ?: 0L
        val end = after?.endMs ?: Long.MAX_VALUE
        if (trims.editing.value == songId && after != null) {
            if (start != (before?.startMs ?: 0L)) return start
            if (end != (before?.endMs ?: after.durationMs)) return maxOf(start, end - END_PREVIEW_MS)
        }
        return if (position in start until end) position else start
    }

    private companion object {
        const val CROSSFADE_POLL_MS = 100L
        const val SEEK_TOLERANCE_MS = 250L
        const val END_PREVIEW_MS = 4_000L
    }
}
