package com.tanos.inami.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.OnlineMixPick
import com.tanos.inami.data.OnlineMixRepository
import com.tanos.inami.data.OnlineMixRequest
import com.tanos.inami.data.OnlineMixSeed
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.history.LastFmTrackIdentity
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.OnlineMixSettings
import com.tanos.inami.playback.queue.MediaItemMapper
import com.tanos.inami.playback.queue.StreamMediaCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Keeps a few online picks lined up in the Smart Shuffle queue, one every [OnlineMixSettings.interval] songs.
 * Picks are found once the playing song has run for a few seconds, so skipping through songs costs nothing, and
 * one more is added as soon as a song finishes. Every call happens on the player's (main) thread.
 */
@UnstableApi
internal class SmartShuffleOnlineMixer(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val computeDispatcher: CoroutineDispatcher,
    private val onlineMix: OnlineMixRepository,
    private val streamingRepository: StreamingRepository,
    private val streamCache: StreamMediaCache,
    private val schedule: OnlinePickSchedule,
    /** A pick just joined the queue, still under its raw upload name. */
    private val onPickAdded: (Player) -> Unit = {},
    private val queueForm: (MediaItemSpec) -> MediaItemSpec = { it },
) {
    private val picksByMediaId = LinkedHashMap<String, OnlineMixPick>()
    private val pickedKeys = LinkedHashSet<String>()
    private val recentSongs = ArrayDeque<OnlineMixSeed>()
    private var pickJob: Job? = null
    private val preloadJobs = LinkedHashMap<String, Job>()
    private var failuresThisSong = 0
    private var extraAfterSongEnd = false

    /** Queue song ids of the online picks, for marking them in the queue. Rebuilt only when picks change. */
    var mixedInSongIds: Set<Long> = emptySet()
        private set

    fun isMixSong(mediaId: String?): Boolean = mediaId != null && mediaId in picksByMediaId

    fun onTransition(player: Player, item: MediaItem?, reason: Int, settings: OnlineMixSettings, active: Boolean): String? {
        if (!active || item == null) {
            if (!active) reset()
            return null
        }
        failuresThisSong = 0
        forgetGonePicks(player)
        // A song that played to its end makes room for one more pick right away.
        extraAfterSongEnd = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
        if (extraAfterSongEnd) fill(player, settings)
        val pick = picksByMediaId[item.mediaId] ?: return null
        schedule.remove(listOf(item.mediaId))
        return "Online pick · ${pick.reason}"
    }

    /** Called with the playback position while playing. */
    fun onTick(player: Player, positionMs: Long, settings: OnlineMixSettings, active: Boolean) {
        if (!active || positionMs < FILL_AFTER_MS) return
        fill(player, settings)
    }

    fun reset() {
        cancelWork()
        schedule.clear()
        failuresThisSong = 0
        extraAfterSongEnd = false
    }

    fun release() {
        reset()
        picksByMediaId.clear()
        pickedKeys.clear()
        recentSongs.clear()
        mixedInSongIds = emptySet()
    }

    private fun fill(player: Player, settings: OnlineMixSettings) {
        if (pickJob?.isActive == true || failuresThisSong >= MAX_FAILURES_PER_SONG) return
        val target = settings.lookahead.coerceAtLeast(1) + if (extraAfterSongEnd) 1 else 0
        val upcoming = upcomingIndices(player)
        if (upcoming.count { isMixSong(player.getMediaItemAt(it).mediaId) } >= target) return
        val current = player.currentMediaItem ?: return
        rememberSession(current)
        val anchorIndex = anchorIndex(player, upcoming, settings.interval)
        startPick(player, anchorIndex?.let(player::getMediaItemAt) ?: current, settings)
    }

    /**
     * The song the next pick follows: [interval] songs after the last lined-up pick, or after the playing song
     * when none is lined up yet (the playing song counts as one). Null means right after the playing song.
     */
    private fun anchorIndex(player: Player, upcoming: List<Int>, interval: Int): Int? {
        val lastPick = upcoming.indexOfLast { isMixSong(player.getMediaItemAt(it).mediaId) }
        val songsBetween = interval.coerceAtLeast(1) - if (lastPick < 0) 1 else 0
        if (songsBetween <= 0) return lastPick.takeIf { it >= 0 }?.let(upcoming::get)
        var counted = 0
        for (position in lastPick + 1 until upcoming.size) {
            if (isMixSong(player.getMediaItemAt(upcoming[position]).mediaId)) continue
            counted++
            if (counted == songsBetween) return upcoming[position]
        }
        return upcoming.lastOrNull()
    }

    private fun startPick(player: Player, seed: MediaItem, settings: OnlineMixSettings) {
        val seedTitle = seed.mediaMetadata.title?.toString().orEmpty()
        val seedArtist = seed.mediaMetadata.artist?.toString().orEmpty()
        val queued = queuedSongs(player)
        val picked = pickedKeys.toList()
        val sessionSeeds = recentSongs.toList()
        val interval = settings.interval
        pickJob = scope.launch {
            try {
                val request = withContext(computeDispatcher) {
                    OnlineMixRequest(
                        seedTitle = seedTitle,
                        seedArtist = seedArtist,
                        kinds = settings.kinds,
                        excludedKeys = queuedKeys(queued) + picked,
                        excludedTitles = queuedTitles(queued),
                        randomSeed = Random.nextLong(),
                        sessionSeeds = sessionSeeds,
                    )
                }
                val pick = onlineMix.pick(request) ?: return@launch onPickFailed()
                val resolved = streamingRepository.resolveToSpecForLater(pick.track)
                if (resolved !is InamiResult.Success) return@launch onPickFailed()
                val spec = queueForm(resolved.data)
                if (player.indexOf(spec.id) != null || player.currentMediaItem == null) return@launch onPickFailed()
                // The queue may have moved on while the pick was found, so its place is worked out now.
                val upcoming = upcomingIndices(player)
                val anchor = anchorIndex(player, upcoming, interval)?.let { player.getMediaItemAt(it).mediaId }
                    ?: player.currentMediaItem?.mediaId
                    ?: return@launch
                picksByMediaId[spec.id] = pick
                pickedKeys += pick.identityKey
                trimHistory()
                // Scheduled before it is added, so the shuffle order puts it in place as soon as it arrives.
                schedule.schedule(spec.id, anchor)
                player.addMediaItem(MediaItemMapper.fromSpec(spec))
                onPickAdded(player)
                failuresThisSong = 0
                preloadJobs.remove(spec.id)?.cancel()
                preloadJobs[spec.id] = scope.launch {
                    try {
                        streamCache.preloadFully(spec, ioDispatcher)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                    } finally {
                        preloadJobs.remove(spec.id)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onPickFailed()
            }
        }
    }

    /** The playing song and the ones before it, nearest first; picks follow the session, not a single song. */
    private fun rememberSession(item: MediaItem) {
        val title = item.mediaMetadata.title?.toString().orEmpty()
        val artist = item.mediaMetadata.artist?.toString().orEmpty()
        if (title.isBlank() || artist.isBlank()) return
        val seed = OnlineMixSeed(title, artist)
        if (recentSongs.firstOrNull() == seed) return
        recentSongs.remove(seed)
        recentSongs.addFirst(seed)
        while (recentSongs.size > MAX_SESSION_SONGS) recentSongs.removeLast()
    }

    private class QueuedSong(val title: String, val artist: String)

    private fun queuedSongs(player: Player): List<QueuedSong> {
        val timeline = player.currentTimeline
        val window = Timeline.Window()
        return List(timeline.windowCount) { index ->
            val metadata = timeline.getWindow(index, window).mediaItem.mediaMetadata
            QueuedSong(metadata.title?.toString().orEmpty(), metadata.artist?.toString().orEmpty())
        }
    }

    private fun queuedKeys(queued: List<QueuedSong>): Set<String> = queued.mapNotNullTo(HashSet()) { song ->
        if (song.title.isBlank() || song.artist.isBlank()) null else LastFmTrackIdentity.trackKey(null, song.artist, song.title)
    }

    /**
     * The same song can be tagged differently online (a romanised artist against a native name), so the title alone
     * has to keep a queued song out of the picks as well.
     */
    private fun queuedTitles(queued: List<QueuedSong>): Set<String> = queued.mapNotNullTo(HashSet()) { song ->
        song.title.trim().lowercase().takeIf(String::isNotEmpty)
    }

    /** Picks that played or were removed from the queue no longer need a place in the order. */
    private fun forgetGonePicks(player: Player) {
        val upcoming = upcomingIndices(player).mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }
        val gone = schedule.anchorsByPick.value.keys.filterNot(upcoming::contains)
        schedule.remove(gone)
        gone.forEach { preloadJobs.remove(it)?.cancel() }
    }

    private fun onPickFailed() {
        failuresThisSong++
    }

    private fun cancelWork() {
        pickJob?.cancel()
        pickJob = null
        preloadJobs.values.forEach(Job::cancel)
        preloadJobs.clear()
    }

    private fun trimHistory() {
        while (pickedKeys.size > MAX_REMEMBERED_PICKS) pickedKeys.remove(pickedKeys.first())
        if (picksByMediaId.size > MAX_REMEMBERED_PICKS) {
            picksByMediaId.keys.take(picksByMediaId.size - MAX_REMEMBERED_PICKS).forEach(picksByMediaId::remove)
        }
        mixedInSongIds = picksByMediaId.keys.mapTo(HashSet(picksByMediaId.size), MediaItemMapper::songIdOf)
    }

    private fun upcomingIndices(player: Player): List<Int> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty || player.currentMediaItemIndex == C.INDEX_UNSET) return emptyList()
        val indices = ArrayList<Int>()
        var index = player.currentMediaItemIndex
        while (indices.size < MAX_UPCOMING_WALK) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            indices += index
        }
        return indices
    }

    private fun Player.indexOf(mediaId: String): Int? =
        (0 until mediaItemCount).firstOrNull { getMediaItemAt(it).mediaId == mediaId }

    private companion object {
        const val FILL_AFTER_MS = 4_500L
        const val MAX_FAILURES_PER_SONG = 3
        const val MAX_SESSION_SONGS = 6
        const val MAX_UPCOMING_WALK = 200
        const val MAX_REMEMBERED_PICKS = 200
    }
}
