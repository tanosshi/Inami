package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.tanos.inami.data.analysis.LoudnessProbe
import com.tanos.inami.data.analysis.SongAnalysis
import com.tanos.inami.data.analysis.SongAnalysisRepository
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The audio index as the playback service reads it: synchronous lookups from a warm cache, refilled around the
 * current song whenever the queue moves, so a transition never waits on the database.
 */
internal class PlaybackAnalysis(
    private val repository: SongAnalysisRepository,
    private val loudnessProbe: LoudnessProbe,
    private val scope: CoroutineScope,
) {
    private var prefetchJob: Job? = null

    fun analysisOf(item: MediaItem?): SongAnalysis? = item?.let(::localSongId)?.let(repository::cached)

    fun loudnessOf(item: MediaItem?): Double? {
        val songId = item?.let(::localSongId) ?: return null
        repository.cached(songId)?.loudnessDbfs?.let { return it }
        val uri = item.localConfiguration?.uri ?: return null
        return loudnessProbe.cached(songId, uri)
    }

    fun prefetchAround(player: Player, onLoaded: () -> Unit) {
        val ids = upcomingItems(player).mapNotNull(::localSongId).filter { repository.cached(it) == null }
        if (ids.isEmpty()) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            repository.prefetch(ids)
            if (ids.any { repository.cached(it) != null }) onLoaded()
        }
    }

    fun nextItem(player: Player): MediaItem? {
        val index = player.nextMediaItemIndex
        if (index == C.INDEX_UNSET) return null
        return runCatching { player.getMediaItemAt(index) }.getOrNull()
    }

    private fun upcomingItems(player: Player): List<MediaItem> {
        val items = ArrayList<MediaItem>(PREFETCH_AHEAD + 1)
        player.currentMediaItem?.let(items::add)
        val timeline = player.currentTimeline
        var index = player.currentMediaItemIndex
        repeat(PREFETCH_AHEAD) {
            if (timeline.isEmpty || index == C.INDEX_UNSET) return items
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) return items
            runCatching { player.getMediaItemAt(index) }.getOrNull()?.let(items::add)
        }
        return items
    }

    fun release() {
        prefetchJob?.cancel()
    }

    companion object {
        private const val PREFETCH_AHEAD = 3

        fun localSongId(item: MediaItem): Long? =
            item.mediaId.toLongOrNull().takeIf { MediaItemMapper.sourceOf(item) == SongSource.LOCAL }
    }
}
