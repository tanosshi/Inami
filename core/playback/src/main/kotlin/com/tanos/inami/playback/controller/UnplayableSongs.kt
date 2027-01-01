package com.tanos.inami.playback.controller

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.AiMusicBlockedException
import com.tanos.inami.data.isAiMusicBlock
import com.tanos.inami.model.AiMusicFilter
import com.tanos.inami.model.PlaybackErrorSummary
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.queue.MediaItemMapper

/** What happens to a song that can't play: skip it, take it out of the queue, or stop with an explanation. */
@UnstableApi
internal class UnplayableSongs(
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
) {
    /** The song a skip landed on; its notice stays while that song plays. */
    var skippedToMediaId: String? = null
    var consecutiveSkips = 0

    /**
     * No source left and no skip possible (queue end or the skip limit): park the player in an error state instead of
     * leaving the bar spinning on a stream that will never start.
     */
    fun settle(player: Player) {
        if (preferences.isSmartShuffling(player)) return
        session.pendingStreamMediaId = null
        if (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE) {
            player.stop()
        }
    }

    /**
     * No source could play this online song: move on to the next one with a notice instead of stopping on an error.
     * Smart Shuffle's local stand-in takes precedence, and a run of dead songs stops after a few skips so a queue of
     * broken links cannot loop forever.
     */
    fun skip(player: Player, failedItem: MediaItem): Boolean {
        if (
            !preferences.skipUnplayableStreams ||
            preferences.isSmartShuffling(player) ||
            MediaItemMapper.sourceOf(failedItem) != SongSource.STREAM ||
            player.currentMediaItem?.mediaId != failedItem.mediaId ||
            !player.hasNextMediaItem() ||
            consecutiveSkips >= MAX_CONSECUTIVE_SKIPS
        ) {
            return false
        }
        consecutiveSkips++
        val reason = PlaybackErrorSummary.from(session.state.value.playbackError.orEmpty()).title
        val title = failedItem.mediaMetadata.title?.toString()?.takeIf(String::isNotBlank)
        val nextIndex = player.nextMediaItemIndex
        skippedToMediaId = player.getMediaItemAt(nextIndex).mediaId
        if (session.pendingStreamMediaId == failedItem.mediaId) session.pendingStreamMediaId = null
        session.state.value = session.state.value.copy(
            playbackError = null,
            playbackNotice = if (title != null) {
                "Skipped \u201c$title\u201d. $reason."
            } else {
                "Skipped a song. $reason."
            },
        )
        player.seekTo(nextIndex, 0L)
        player.prepare()
        player.play()
        return true
    }

    /** Takes a song by a listed AI artist out of the queue, so a repeated queue never comes back to it. */
    fun dropAiMusic(player: Player, item: MediaItem) {
        if (session.pendingStreamMediaId == item.mediaId) session.pendingStreamMediaId = null
        val isCurrent = player.currentMediaItem?.mediaId == item.mediaId
        val index = if (isCurrent) player.currentMediaItemIndex else player.indexOfMediaId(item.mediaId)
        if (index == C.INDEX_UNSET) return
        if (!isCurrent) {
            player.removeMediaItem(index)
            return
        }
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val next = player.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next == index) {
            player.stop()
            session.state.value = session.state.value.copy(playbackError = AiMusicBlockedException(title).message)
            return
        }
        skippedToMediaId = player.getMediaItemAt(next).mediaId
        session.state.value = session.state.value.copy(
            playbackError = null,
            playbackNotice = if (title.isBlank()) "Skipped a song by an AI artist." else "Skipped \u201c$title\u201d: its artist is on your AI music lists.",
        )
        player.seekTo(next, 0L)
        player.removeMediaItem(index)
        player.prepare()
        player.play()
    }

    private companion object {
        const val MAX_CONSECUTIVE_SKIPS = 5
    }
}

internal fun AiMusicFilter?.blocks(item: MediaItem): Boolean =
    this != null && !isEmpty && MediaItemMapper.sourceOf(item) == SongSource.STREAM &&
        item.toRemoteTrack()?.let { track -> blocks(track) } == true

internal fun InamiResult<*>?.isAiMusicBlock(): Boolean = this is InamiResult.Error && throwable.isAiMusicBlock()
