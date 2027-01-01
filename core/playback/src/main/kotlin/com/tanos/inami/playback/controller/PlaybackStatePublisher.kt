package com.tanos.inami.playback.controller

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.playback.CrossfadeTarget
import com.tanos.inami.playback.SmartShuffleOnlineMixer
import com.tanos.inami.playback.TrackGap
import com.tanos.inami.playback.crossfadeTarget
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.resolveDisplayedCrossfadeTarget
import com.tanos.inami.playback.resolveDisplayedMediaItemIndex
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Turns what the player is doing into the state and position that screens show. */
@UnstableApi
internal class PlaybackStatePublisher(
    private val context: Context,
    private val session: PlayerSession,
    private val preferences: PlayerPreferences,
    private val songRadio: SongRadio,
    private val onlineMixer: SmartShuffleOnlineMixer,
    private val continuation: QueueContinuation,
    private val trackGap: TrackGap,
    private val isLoadingAddress: (mediaId: String) -> Boolean,
    private val onTick: (Player) -> Unit,
) {
    private val scope = session.scope
    val position = MutableStateFlow(PlaybackPositionState())
    var crossfadeTarget: CrossfadeTarget? = null

    private var pendingSeekMs: Long? = null
    private var pendingSeekAtMs = 0L
    private var pendingSeekSongId: Long? = null
    private var seekCount = 0
    private var tickerJob: Job? = null
    private var bufferingIndicatorJob: Job? = null
    private var bufferingIndicatorMediaId: String? = null
    private var bufferingIndicatorVisible = false

    /** Shows the new position at once instead of waiting for the player to get there. */
    fun onSeek(player: Player, positionMs: Long) {
        pendingSeekMs = positionMs.coerceAtLeast(0L)
        pendingSeekAtMs = SystemClock.elapsedRealtime()
        pendingSeekSongId = session.state.value.currentSong?.id
        seekCount++
        publishPosition(player, positionMs)
    }

    fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    /** Reuses Song instances so queue comparisons hit the identity check instead of deep equals. */
    private var queueSongs = IdentityHashMap<MediaItem, Song>()

    private fun queueSongsOf(player: Player): List<Song> {
        val previous = queueSongs
        val next = IdentityHashMap<MediaItem, Song>(player.mediaItemCount)
        val songs = List(player.mediaItemCount) { index ->
            val item = player.getMediaItemAt(index)
            (previous[item] ?: item.toSong()).also { next[item] = it }
        }
        queueSongs = next
        return songs
    }

    private var loggedQueueSignature: String? = null

    private fun logQueueChange(order: List<Int>, current: Int, size: Int, shuffling: Boolean, smart: Boolean) {
        val signature = "$size|$current|$shuffling|$smart|" + order.take(10) + "|" + order.hashCode()
        if (signature == loggedQueueSignature) return
        loggedQueueSignature = signature
        Log.i(
            "InamiQueue",
            "order=${order.take(10)} size=$size current=$current shuffle=$shuffling smart=$smart hash=${order.hashCode()}",
        )
    }

    fun publish(player: Player) {
        val items = queueSongsOf(player)
        val displayedIndex = displayedIndex(player)
        val displayedItem = displayedIndex.takeIf { it in 0 until player.mediaItemCount }
            ?.let(player::getMediaItemAt)
        val pendingId = session.pendingStreamMediaId
        if (pendingId != null && player.playbackState == Player.STATE_IDLE) {
            resetBufferingIndicator()
            val pendingSong = displayedItem?.takeIf { it.mediaId == pendingId }?.toSong()
                ?: session.state.value.currentSong
            val queue = if (items.isNotEmpty()) items else session.state.value.queue
            session.state.value = session.state.value.copy(
                currentSong = pendingSong,
                queue = queue,
                currentIndex = if (displayedItem?.mediaId == pendingId) displayedIndex else session.state.value.currentIndex,
                isPlaying = false,
                isBuffering = true,
                isBufferingIndicatorVisible = true,
                positionMs = 0L,
                durationMs = 0L,
                playbackError = null,
            )
            if (displayedItem?.mediaId == pendingId) {
                publishPosition(player)
            } else {
                position.value = PlaybackPositionState(songId = pendingSong?.id, seekCount = seekCount)
            }
            return
        }
        val playOrder = buildList {
            val timeline = player.currentTimeline
            if (!timeline.isEmpty && displayedIndex in 0 until timeline.windowCount) {
                var index = timeline.getFirstWindowIndex(player.shuffleModeEnabled)
                while (index != C.INDEX_UNSET && size < timeline.windowCount) {
                    add(index)
                    index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                }
            }
        }
        logQueueChange(playOrder, displayedIndex, items.size, player.shuffleModeEnabled, preferences.smartShuffleEnabled)
        val isStream = displayedItem?.let { MediaItemMapper.sourceOf(it) == SongSource.STREAM } ?: false
        // A refused stream leaves the player idle until its new address arrives; to the listener that is loading.
        val isBufferingNow = player.playWhenReady && (
            player.playbackState == Player.STATE_BUFFERING ||
                player.playbackState == Player.STATE_IDLE && displayedItem != null && isLoadingAddress(displayedItem.mediaId)
            )
        val visibleStreamBuffering = updateBufferingIndicator(
            player = player,
            mediaId = displayedItem?.mediaId,
            isStream = isStream,
            isBuffering = isBufferingNow,
        )
        val publishedBuffering = if (isStream) visibleStreamBuffering else isBufferingNow
        val fadeTarget = player.crossfadeDisplayedTarget()

        session.state.value = session.state.value.copy(
            currentSong = displayedItem?.let { queueSongs[it] ?: it.toSong() },
            queue = items,
            currentIndex = displayedIndex,
            playOrder = playOrder,
            mixedInSongIds = onlineMixer.mixedInSongIds,
            queueEndSongIds = continuation.addedSongIds,
            onlineRadioShuffle = songRadio.isOnlineRadioActive(player),
            onlineRadioOnHold = songRadio.isOnlineRadioAvailable(),
            isPlaying = player.isPlaying || trackGap.waiting.value,
            isBuffering = isBufferingNow,
            isBufferingIndicatorVisible = publishedBuffering,
            positionMs = fadeTarget?.positionAt(SystemClock.elapsedRealtime()) ?: player.currentPosition.coerceAtLeast(0L),
            durationMs = fadeTarget?.durationMs?.takeIf { it > 0L } ?: player.duration.coerceAtLeast(0L),
            repeatMode = player.repeatMode.toDomainRepeat(),
            shuffleEnabled = player.shuffleModeEnabled,
            playbackError = if (player.playbackState == Player.STATE_READY) null else session.state.value.playbackError,
        )
        publishPosition(player)
    }

    private fun updateBufferingIndicator(
        player: Player,
        mediaId: String?,
        isStream: Boolean,
        isBuffering: Boolean,
    ): Boolean {
        if (!isStream || !isBuffering || mediaId == null) {
            resetBufferingIndicator()
            return false
        }
        if (bufferingIndicatorMediaId != mediaId) {
            resetBufferingIndicator()
            bufferingIndicatorMediaId = mediaId
        }
        if (bufferingIndicatorVisible) return true
        if (bufferingIndicatorJob?.isActive != true) {
            bufferingIndicatorJob = scope.launch {
                delay(BUFFERING_INDICATOR_DELAY_MS)
                bufferingIndicatorJob = null
                val liveItem = player.currentMediaItem
                val stillBuffering = liveItem?.mediaId == mediaId &&
                    MediaItemMapper.sourceOf(liveItem) == SongSource.STREAM &&
                    player.playWhenReady &&
                    player.playbackState == Player.STATE_BUFFERING
                if (stillBuffering) {
                    bufferingIndicatorVisible = true
                    PlaybackHaptics.playBufferStutter(context)
                    publish(player)
                }
            }
        }
        return false
    }

    private fun resetBufferingIndicator() {
        bufferingIndicatorJob?.cancel()
        bufferingIndicatorJob = null
        bufferingIndicatorMediaId = null
        bufferingIndicatorVisible = false
    }

    fun audibleCrossfadeTargetIndex(player: Player): Int? {
        crossfadeTarget?.takeIf { player.currentMediaItem?.mediaId != it.mediaId } ?: return null
        return displayedIndex(player).takeIf { it != player.currentMediaItemIndex }
    }

    private fun Player.crossfadeDisplayedTarget(): CrossfadeTarget? = resolveDisplayedCrossfadeTarget(
        target = crossfadeTarget,
        currentIndex = currentMediaItemIndex,
        currentMediaId = currentMediaItem?.mediaId,
        mediaIds = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId },
    )

    fun displayedIndex(player: Player): Int = with(player) {
        resolveDisplayedMediaItemIndex(
            currentIndex = currentMediaItemIndex,
            mediaIds = (0 until mediaItemCount).map { getMediaItemAt(it).mediaId },
            crossfadeMediaId = crossfadeTarget?.mediaId,
        )
    }

    fun updateTicker(player: Player) {
        if (player.isPlaying) {
            if (tickerJob?.isActive == true) return
            tickerJob = scope.launch {
                while (isActive) {
                    delay(POSITION_POLL_MS)
                    publishPosition(player)
                    onTick(player)
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun publishPosition(player: Player, explicitPositionMs: Long? = null) {
        val nowMs = SystemClock.elapsedRealtime()
        val songId = session.state.value.currentSong?.id
        if (pendingSeekSongId != songId) pendingSeekMs = null
        val requested = pendingSeekMs
        val heldPositionMs = if (explicitPositionMs != null || requested == null) {
            null
        } else if (
            abs(player.currentPosition - requested) <= PENDING_SEEK_TOLERANCE_MS ||
            nowMs - pendingSeekAtMs >= PENDING_SEEK_TIMEOUT_MS
        ) {
            pendingSeekMs = null
            null
        } else {
            requested
        }
        val fadeTarget = if (explicitPositionMs == null && heldPositionMs == null) {
            player.crossfadeDisplayedTarget()
        } else {
            null
        }
        val positionMs = (explicitPositionMs ?: heldPositionMs ?: fadeTarget?.positionAt(nowMs) ?: player.currentPosition)
            .coerceAtLeast(0L)
        position.value = PlaybackPositionState(
            positionMs = positionMs,
            bufferedPositionMs = if (fadeTarget != null) positionMs else player.bufferedPosition.coerceAtLeast(0L),
            sampledAtElapsedRealtimeMs = nowMs,
            seekCount = seekCount,
            songId = songId,
        )
    }

    private companion object {
        const val POSITION_POLL_MS = 500L
        const val PENDING_SEEK_TOLERANCE_MS = 1_000L
        const val PENDING_SEEK_TIMEOUT_MS = 750L
        const val BUFFERING_INDICATOR_DELAY_MS = 300L
    }
}
