package com.tanos.inami.playback.queue

import com.tanos.inami.playback.SwitchablePlayer
import com.tanos.inami.model.visibleTextOrNull
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.remote.backend.RemoteUris
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

class RestoredQueue(
    val items: List<MediaItem>,
    val startIndex: Int,
    val startPositionMs: Long,
    val shuffleOrder: IntArray?,
    val shuffleEnabled: Boolean,
    val repeatMode: Int,
    /** The saved queue this came from, when the two differ: a memory card is out, or other songs play first. */
    val fuller: FullerQueue? = null,
)

/** [indexOf] gives a song's place in the saved queue by its place in the player, -1 for one that isn't in it. */
class FullerQueue(val revision: Long, val indexOf: IntArray, val mediaIds: List<String>)

@UnstableApi
class PlaybackQueuePersistence @Inject constructor(
    private val store: PlaybackQueueStore,
    @param:LocalBackend private val musicRepository: MusicRepository,
    private val streamingRepository: StreamingRepository,
) {
    private var player: Player? = null
    private var scope: CoroutineScope? = null
    private var saveJob: Job? = null
    private var tickerJob: Job? = null
    private var queueDirty = true
    private var revision = 0L
    private var savedIndexOf = IntArray(0)
    private var savedMediaIds = emptyList<String>()
    private var keptAsSaved: RestoredQueue? = null

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !showsKeptQueue()) markQueueChanged()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (keptAsSaved?.shuffleEnabled != shuffleModeEnabled) markQueueChanged()
        }

        override fun onRepeatModeChanged(repeatMode: Int) = scheduleSave()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = scheduleSave()

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) scheduleSave()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            tickerJob?.cancel()
            tickerJob = if (isPlaying) startTicker() else null
            if (!isPlaying) scheduleSave()
        }
    }

    fun attach(player: Player, scope: CoroutineScope) {
        this.player = player
        this.scope = scope
        player.addListener(listener)
    }

    fun saveNow() {
        saveJob?.cancel()
        save()
    }

    fun detach() {
        saveJob?.cancel()
        tickerJob?.cancel()
        player?.removeListener(listener)
        player = null
        scope = null
    }

    fun restoreInto(player: SwitchablePlayer, restored: RestoredQueue): Boolean {
        if (player.mediaItemCount > 0) return false
        keepAsSaved(restored)
        player.setMediaItems(restored.items, restored.startIndex, restored.startPositionMs.takeIf { it > 0L } ?: C.TIME_UNSET)
        restored.shuffleOrder?.let { order ->
            player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime())
        }
        player.shuffleModeEnabled = restored.shuffleEnabled
        player.repeatMode = restored.repeatMode
        // A song that already has its media loads paused, so its length and position are known and the bar
        // works before the first play. One still waiting for its stream source stays idle until it is played.
        val current = restored.items.getOrNull(restored.startIndex)
        // One on the user's own server stays idle too: opening the app must not wait for a server that may be off.
        if (current != null && !MediaItemMapper.isPendingStream(current) && !MediaItemMapper.isPendingRemote(current) &&
            !MediaItemMapper.isOwnNetwork(current)
        ) {
            player.prepare()
        }
        return true
    }

    /** For a queue the media session puts into [player] itself: gives it its saved shuffle order once it is there. */
    fun expect(player: SwitchablePlayer, restored: RestoredQueue) {
        keepAsSaved(restored)
        val order = restored.shuffleOrder?.takeIf { restored.shuffleEnabled } ?: return
        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
                player.removeListener(this)
                if (player.holds(restored.items)) player.shuffleOrder = ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime())
            }
        })
    }

    /** As long as nobody changes the queue, the file keeps the songs that can't be shown now. */
    private fun keepAsSaved(restored: RestoredQueue) {
        val fuller = restored.fuller ?: return
        keptAsSaved = restored
        revision = fuller.revision
        savedIndexOf = fuller.indexOf
        savedMediaIds = fuller.mediaIds
        queueDirty = false
    }

    private fun showsKeptQueue(): Boolean {
        val kept = keptAsSaved ?: return false
        return player?.holds(kept.items) == true
    }

    suspend fun load(): RestoredQueue? = read()?.first

    /** The queue as it can be shown now, and how its songs stand in the saved one. */
    private suspend fun read(): Pair<RestoredQueue, FullerQueue>? {
        val (queue, position) = store.load() ?: return null
        val libraryIds = queue.entries.mapNotNull { (it as? QueueEntry.Library)?.songId }
        val songsById = musicRepository.getPlayableSongs(libraryIds).associateBy(Song::id)
        val items = ArrayList<MediaItem>(queue.entries.size)
        val newIndexOf = IntArray(queue.entries.size) { -1 }
        queue.entries.forEachIndexed { index, entry ->
            val item = when (entry) {
                is QueueEntry.Library -> songsById[entry.songId]?.let(MediaItemMapper::fromSong)
                is QueueEntry.Online -> if (entry.spec.source == SongSource.STREAM && !streamingRepository.isAvailable &&
                    !MediaItemMapper.isOwnNetwork(entry.spec.uri)
                ) {
                    null
                } else MediaItemMapper.fromSpec(entry.spec).let { item ->
                    val kept = if (entry.polished) MediaItemMapper.markPolished(item) else item
                    if (MediaItemMapper.isPendingStream(kept) || MediaItemMapper.isPendingRemote(kept)) {
                        MediaItemMapper.markRestored(kept)
                    } else {
                        kept
                    }
                }
            }
            if (item != null) {
                newIndexOf[index] = items.size
                items += item
            }
        }
        if (items.isEmpty()) return null

        val savedIndex = position?.let { saved ->
            saved.index.takeIf { queue.entries.getOrNull(it)?.mediaId == saved.mediaId }
                ?: queue.entries.indexOfFirst { it.mediaId == saved.mediaId }
        } ?: -1
        val keptIndex = savedIndex.takeIf { it >= 0 }?.let { newIndexOf[it] } ?: -1
        val (startIndex, startPositionMs) = when {
            keptIndex >= 0 -> keptIndex to (position?.positionMs ?: 0L).coerceAtLeast(0L)
            savedIndex >= 0 -> nextKept(newIndexOf, savedIndex, items.size) to 0L
            else -> 0 to 0L
        }
        val shuffleOrder = queue.shuffleOrder
            .map { old -> newIndexOf.getOrElse(old) { -1 } }
            .filter { it >= 0 }
            .takeIf { it.size == items.size && it.toSet().size == items.size }
            ?.toIntArray()
        val saved = FullerQueue(
            revision = queue.revision,
            indexOf = newIndexOf.indices.filter { newIndexOf[it] >= 0 }.toIntArray(),
            mediaIds = queue.entries.map(QueueEntry::mediaId),
        )
        return RestoredQueue(
            items = items,
            startIndex = startIndex,
            startPositionMs = startPositionMs,
            shuffleOrder = shuffleOrder,
            shuffleEnabled = position?.shuffleEnabled ?: false,
            repeatMode = position?.repeatMode ?: Player.REPEAT_MODE_OFF,
            fuller = saved.takeIf { items.size < queue.entries.size },
        ) to saved
    }

    /**
     * [load] for a cold start without the app's UI (headset button, system media controls). Android stops a service
     * that starts without playing soon, so the queue begins at a song that can play now. The others stay in it and
     * are looked up when their turn comes. When none can play now, [standIns] play first and the queue follows them.
     * Null when there are none either.
     */
    suspend fun loadForHeadlessPlayback(standIns: suspend () -> List<MediaItem>): RestoredQueue? {
        val (restored, saved) = read() ?: return null
        val current = restored.items[restored.startIndex]
        val ready = when {
            MediaItemMapper.isPendingStream(current) -> withTimeoutOrNull(HEADLESS_RESOLVE_TIMEOUT_MS) { resolveStream(current) }
            MediaItemMapper.isPendingRemote(current) -> null
            else -> current
        }
        if (ready != null) {
            return restored.startingAt(
                index = restored.startIndex,
                positionMs = restored.startPositionMs,
                items = restored.items.toMutableList().also { it[restored.startIndex] = ready },
            )
        }
        val order = restored.shuffleOrder?.takeIf { restored.shuffleEnabled }?.toList() ?: restored.items.indices.toList()
        val from = order.indexOf(restored.startIndex)
        val next = (order.drop(from) + order.take(from)).firstOrNull { index ->
            val item = restored.items[index]
            !MediaItemMapper.isPendingStream(item) && !MediaItemMapper.isPendingRemote(item)
        } ?: return standIns().takeIf { it.isNotEmpty() }?.let { restored.startingWith(it, saved) }
        return restored.startingAt(next, positionMs = 0L)
    }

    /** Puts [songs] in front of the current song. They aren't part of the saved queue, which stays as it is. */
    private fun RestoredQueue.startingWith(songs: List<MediaItem>, saved: FullerQueue): RestoredQueue {
        val at = startIndex
        val inserted = List(songs.size) { at + it }
        val order = shuffleOrder?.let { order ->
            val moved = order.map { if (it < at) it else it + songs.size }
            val turn = order.indexOf(at)
            (moved.take(turn) + inserted + moved.drop(turn)).toIntArray()
        }
        return RestoredQueue(
            items = items.take(at) + songs + items.drop(at),
            startIndex = at,
            startPositionMs = 0L,
            shuffleOrder = order,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            fuller = FullerQueue(
                revision = saved.revision,
                indexOf = (saved.indexOf.take(at) + songs.map { -1 } + saved.indexOf.drop(at)).toIntArray(),
                mediaIds = saved.mediaIds,
            ),
        )
    }

    private fun RestoredQueue.startingAt(index: Int, positionMs: Long, items: List<MediaItem> = this.items) =
        RestoredQueue(items, index, positionMs, shuffleOrder, shuffleEnabled, repeatMode, fuller)

    private suspend fun resolveStream(item: MediaItem): MediaItem? {
        val sourceUrl = MediaItemMapper.streamSourceUrlOf(item) ?: return null
        val backend = MediaItemMapper.streamBackendOf(item)
            ?.let { runCatching { StreamSource.valueOf(it) }.getOrNull() }
            ?: return null
        val track = RemoteTrack(
            sourceId = item.mediaId,
            sourceUrl = sourceUrl,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString(),
            durationMs = MediaItemMapper.wantedDurationMsOf(item),
            thumbnailUrl = item.mediaMetadata.artworkUri?.toString(),
            backend = backend,
        )
        val resolved = streamingRepository.resolveToSpec(track) as? InamiResult.Success ?: return null
        val resolvedItem = MediaItemMapper.fromSpec(
            resolved.data.copy(
                id = item.mediaId,
                title = track.title.ifBlank { resolved.data.title },
                artist = track.artist?.visibleTextOrNull() ?: resolved.data.artist,
                artworkUri = track.thumbnailUrl ?: resolved.data.artworkUri,
            ),
        )
        return if (MediaItemMapper.isPolished(item)) MediaItemMapper.markPolished(resolvedItem) else resolvedItem
    }

    private fun markQueueChanged() {
        keptAsSaved = null
        queueDirty = true
        scheduleSave()
    }

    private fun scheduleSave() {
        val activeScope = scope ?: return
        saveJob?.cancel()
        saveJob = activeScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            save()
        }
    }

    private fun startTicker(): Job? = scope?.launch {
        while (isActive) {
            delay(POSITION_SAVE_INTERVAL_MS)
            savePosition(player ?: return@launch)
        }
    }

    private fun save() {
        val current = player ?: return
        if (current.mediaItemCount == 0) {
            if (savedMediaIds.isNotEmpty()) store.clear()
            savedIndexOf = IntArray(0)
            savedMediaIds = emptyList()
            queueDirty = true
            return
        }
        if (queueDirty) saveQueue(current)
        savePosition(current)
    }

    private fun saveQueue(player: Player) {
        val count = player.mediaItemCount
        val indexMap = IntArray(count) { -1 }
        val entries = ArrayList<QueueEntry>(count)
        for (index in 0 until count) {
            val entry = entryOf(player.getMediaItemAt(index)) ?: continue
            indexMap[index] = entries.size
            entries += entry
        }
        val shuffleOrder = if (player.shuffleModeEnabled) {
            playOrder(player.currentTimeline).map { indexMap[it] }.filter { it >= 0 }
        } else {
            emptyList()
        }
        revision = maxOf(revision + 1, System.currentTimeMillis())
        savedIndexOf = indexMap
        savedMediaIds = entries.map(QueueEntry::mediaId)
        queueDirty = false
        store.saveQueue(SavedQueue(revision, entries, shuffleOrder))
    }

    private fun savePosition(player: Player) {
        if (queueDirty || savedMediaIds.isEmpty()) return
        val playerIndex = player.currentMediaItemIndex
        val exactIndex = savedIndexOf.getOrElse(playerIndex) { -1 }
        val index = exactIndex.takeIf { it >= 0 }
            ?: nextKept(savedIndexOf, playerIndex, savedMediaIds.size)
        store.savePosition(
            SavedPosition(
                revision = revision,
                index = index,
                mediaId = savedMediaIds[index],
                positionMs = if (exactIndex >= 0) player.currentPosition.coerceAtLeast(0L) else 0L,
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
            ),
        )
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 750L
        const val POSITION_SAVE_INTERVAL_MS = 10_000L
        const val HEADLESS_RESOLVE_TIMEOUT_MS = 10_000L
    }
}

private const val MAX_SAVED_TEXT_CHARS = 8_192

private fun Player.holds(items: List<MediaItem>): Boolean =
    mediaItemCount == items.size && items.indices.all { getMediaItemAt(it).mediaId == items[it].mediaId }

private fun nextKept(indexMap: IntArray, from: Int, size: Int): Int {
    for (index in from until indexMap.size) if (indexMap[index] >= 0) return indexMap[index]
    for (index in (from - 1).coerceAtMost(indexMap.size - 1) downTo 0) if (indexMap[index] >= 0) return indexMap[index]
    return (size - 1).coerceAtLeast(0)
}

internal fun playOrder(timeline: Timeline): List<Int> {
    if (timeline.isEmpty) return emptyList()
    val order = ArrayList<Int>(timeline.windowCount)
    var index = timeline.getFirstWindowIndex(true)
    while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
        order += index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }
    return order
}

@UnstableApi
internal fun entryOf(item: MediaItem): QueueEntry? {
    val uri = item.localConfiguration?.uri?.toString().orEmpty()
    val metadata = item.mediaMetadata
    fun spec(uri: String, source: SongSource) = MediaItemSpec(
        id = item.mediaId,
        uri = uri,
        title = metadata.title?.toString().orEmpty(),
        artist = metadata.artist?.toString().orEmpty(),
        album = metadata.albumTitle?.toString().orEmpty(),
        artworkUri = metadata.artworkUri?.toString(),
        source = source,
        sourceUrl = MediaItemMapper.streamSourceUrlOf(item),
        sourceBackend = MediaItemMapper.streamBackendOf(item),
        durationMs = MediaItemMapper.wantedDurationMsOf(item),
        trackGainDb = metadata.extras?.takeIf { it.containsKey(MediaItemMapper.EXTRA_TRACK_GAIN_DB) }
            ?.getFloat(MediaItemMapper.EXTRA_TRACK_GAIN_DB)?.toDouble(),
        albumGainDb = metadata.extras?.takeIf { it.containsKey(MediaItemMapper.EXTRA_ALBUM_GAIN_DB) }
            ?.getFloat(MediaItemMapper.EXTRA_ALBUM_GAIN_DB)?.toDouble(),
    )
    val polished = MediaItemMapper.isPolished(item)
    val entry = when (MediaItemMapper.sourceOf(item)) {
        SongSource.LOCAL -> item.mediaId.toLongOrNull()?.let(QueueEntry::Library)
            ?: uri.takeIf(::isDeviceUri)?.let { QueueEntry.Online(spec(it, SongSource.LOCAL)) }
        SongSource.STREAM -> {
            val sourceUrl = MediaItemMapper.streamSourceUrlOf(item)
            val backend = MediaItemMapper.streamBackendOf(item)
            when {
                isDeviceUri(uri) -> QueueEntry.Online(spec(uri, SongSource.STREAM), polished)
                sourceUrl != null && backend != null && backend != StreamSource.SOULSEEK.name ->
                    QueueEntry.Online(spec(sourceUrl, SongSource.STREAM), polished)
                else -> null
            }
        }
        SongSource.REMOTE -> (MediaItemMapper.remoteOriginOf(item) ?: uri.takeIf(RemoteUris::isRemote))
            ?.let { QueueEntry.Online(spec(it, SongSource.REMOTE)) }
    }
    return entry?.takeIf { it !is QueueEntry.Online || it.spec.fitsOnDisk() }
}

private fun isDeviceUri(uri: String): Boolean = uri.startsWith("content://") || uri.startsWith("file://")

private fun MediaItemSpec.fitsOnDisk(): Boolean =
    listOf(id, uri, title, artist, album, artworkUri, sourceUrl, sourceBackend)
        .all { (it?.length ?: 0) <= MAX_SAVED_TEXT_CHARS }
