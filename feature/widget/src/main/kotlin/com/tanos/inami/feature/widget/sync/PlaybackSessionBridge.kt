package com.tanos.inami.feature.widget.sync

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.OutputInfo
import com.tanos.inami.feature.widget.model.QueueEntry
import com.tanos.inami.playback.PlaybackSessionListener
import com.tanos.inami.playback.queue.MediaItemMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Mirrors the playback service's own player, so widgets work without any UI ever connecting. */
@Singleton
class PlaybackSessionBridge @Inject constructor() : PlaybackSessionListener {
    private val mutablePlayer = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = mutablePlayer.asStateFlow()

    override fun onSessionCreated(player: Player) {
        mutablePlayer.value = player
    }

    override fun onSessionReleased() {
        mutablePlayer.value = null
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun reads(): Flow<NowPlayingSnapshot?> = mutablePlayer.flatMapLatest { player ->
        if (player == null) {
            flowOf(null)
        } else {
            callbackFlow {
                val listener = object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        if (events.containsAny(*RELEVANT_EVENTS)) trySend(read(player))
                    }
                }
                trySend(read(player))
                player.addListener(listener)
                awaitClose { player.removeListener(listener) }
            }.flowOn(Dispatchers.Main.immediate)
        }
    }

    suspend fun positionMs(): Long? = withContext(Dispatchers.Main.immediate) {
        mutablePlayer.value?.currentPosition?.coerceAtLeast(0L)
    }

    suspend fun isPlaying(): Boolean = withContext(Dispatchers.Main.immediate) {
        mutablePlayer.value?.playWhenReady == true
    }

    suspend fun songId(): Long? = withContext(Dispatchers.Main.immediate) {
        mutablePlayer.value?.currentMediaItem?.let { MediaItemMapper.songIdOf(it.mediaId) }
    }

    suspend fun shuffleEnabled(): Boolean = withContext(Dispatchers.Main.immediate) {
        mutablePlayer.value?.shuffleModeEnabled == true
    }

    suspend fun repeatMode(): Int = withContext(Dispatchers.Main.immediate) {
        mutablePlayer.value?.repeatMode ?: Player.REPEAT_MODE_OFF
    }

    private fun read(player: Player): NowPlayingSnapshot {
        val item = player.currentMediaItem ?: return NowPlayingSnapshot(sessionActive = true)
        val metadata = player.mediaMetadata
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val index = player.currentMediaItemIndex
        return NowPlayingSnapshot(
            title = (metadata.title ?: metadata.displayTitle ?: item.mediaMetadata.title)?.toString().orEmpty(),
            artist = (metadata.artist ?: metadata.albumArtist ?: item.mediaMetadata.artist)?.toString().orEmpty(),
            album = (metadata.albumTitle ?: item.mediaMetadata.albumTitle)?.toString().orEmpty(),
            artworkUri = (metadata.artworkUri ?: item.mediaMetadata.artworkUri)?.toString(),
            songId = MediaItemMapper.songIdOf(item.mediaId),
            isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
            isBuffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            sampledAtElapsedMs = SystemClock.elapsedRealtime(),
            speed = player.playbackParameters.speed,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            history = player.walk(index, forward = false, limit = QUEUE_PREVIEW),
            upNext = player.walk(index, forward = true, limit = QUEUE_PREVIEW),
            output = OutputInfo(),
            sessionActive = true,
        )
    }

    private fun Player.walk(start: Int, forward: Boolean, limit: Int): List<QueueEntry> {
        val timeline = currentTimeline
        if (timeline.isEmpty || start !in 0 until timeline.windowCount) return emptyList()
        val entries = ArrayList<QueueEntry>(limit)
        var cursor = start
        while (entries.size < limit) {
            cursor = timeline.step(cursor, forward, shuffleModeEnabled)
            if (cursor == C.INDEX_UNSET || cursor == start) break
            val metadata = getMediaItemAt(cursor).mediaMetadata
            entries += QueueEntry(
                index = cursor,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
            )
        }
        return entries
    }

    private fun Timeline.step(index: Int, forward: Boolean, shuffle: Boolean): Int =
        if (forward) {
            getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
        } else {
            getPreviousWindowIndex(index, Player.REPEAT_MODE_OFF, shuffle)
        }

    private companion object {
        const val QUEUE_PREVIEW = 8
        val RELEVANT_EVENTS = intArrayOf(
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_MEDIA_METADATA_CHANGED,
            Player.EVENT_PLAY_WHEN_READY_CHANGED,
            Player.EVENT_PLAYBACK_STATE_CHANGED,
            Player.EVENT_POSITION_DISCONTINUITY,
            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            Player.EVENT_REPEAT_MODE_CHANGED,
            Player.EVENT_TIMELINE_CHANGED,
        )
    }
}
