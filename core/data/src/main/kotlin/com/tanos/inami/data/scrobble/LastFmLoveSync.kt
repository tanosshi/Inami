package com.tanos.inami.data.scrobble

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.Song
import com.tanos.inami.model.onlineTrackKey
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.launch

/**
 * Mirrors likes to Last.fm's loved tracks while scrobbling is on and the like button is set to love. Only individual changes are sent; a
 * large batch (a favourites import or restore) is assumed not to be a listener's intent and skipped.
 *
 * Each song waits until its like has stayed put for [SettleMs]; only a final state that differs from where it started is sent, so
 * tapping like and unlike any number of times sends at most one request. Until it is sent, a change waits in [LastFmLoveQueue].
 */
@Singleton
class LastFmLoveSync @Inject constructor(
    private val favorites: Provider<FavoritesRepository>,
    private val music: Provider<MusicRepository>,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val lastFmRepository: Provider<LastFmRepository>,
    private val queue: LastFmLoveQueue,
) {
    private class PendingLove(val lovedBefore: Boolean, val song: Song?, val job: Job)

    private val pending = ConcurrentHashMap<Long, PendingLove>()

    fun attach(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) { if (queue.all().isNotEmpty()) queue.sendLater() }
        scope.launch {
            favorites.get().observeFavorites()
                .runningFold(null as Pair<Set<Long>?, Set<Long>>?) { previous, current -> previous?.second to current }
                .collect { change ->
                    val (before, after) = change ?: return@collect
                    if (before == null) return@collect
                    val added = after - before
                    val removed = before - after
                    if (added.isEmpty() && removed.isEmpty() || added.size + removed.size > MaxChangesPerBatch) return@collect
                    // A like that moved to another file of the same song is no change.
                    val moved = if (added.isEmpty() || removed.isEmpty()) emptySet() else keysOf(added) intersect keysOf(removed)
                    added.forEach { id -> schedule(scope, id, loved = true, moved) }
                    removed.forEach { id -> schedule(scope, id, loved = false, moved) }
                }
        }
    }

    private suspend fun keysOf(ids: Set<Long>): Set<String> = ids.mapNotNullTo(HashSet()) { songFor(it)?.loveKey() }

    private fun Song.loveKey() = onlineTrackKey(title, artist)

    private suspend fun schedule(scope: CoroutineScope, id: Long, loved: Boolean, moved: Set<String>) {
        if (moved.isNotEmpty() && songFor(id)?.loveKey() in moved) return
        val previous = pending.remove(id)
        previous?.job?.cancel()
        val lovedBefore = previous?.lovedBefore ?: !loved
        // Resolved now: by the time the wait ends the song may have left the queue.
        val song = previous?.song ?: songFor(id)
        val change = song?.takeIf { isOn() }?.let { LoveChange(it.artist, it.title, loved) }
        if (change != null) {
            if (loved != lovedBefore) queue.put(change) else queue.remove(change.copy(loved = !loved))
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            delay(SettleMs)
            if (loved != lovedBefore && change != null) send(change)
        }
        val entry = PendingLove(lovedBefore, song, job)
        pending[id] = entry
        job.invokeOnCompletion { pending.remove(id, entry) }
        job.start()
    }

    private suspend fun isOn(): Boolean {
        val settings = settingsRepository.observeSettings().first()
        return settings.networking.lastFmTrackingEnabled && LikeAction.LAST_FM_LOVE in settings.likeActions
    }

    private suspend fun send(change: LoveChange) {
        if (settingsRepository.observeSettings().first().networking.isOffline) return
        when (lastFmRepository.get().setLoved(change.artist, change.title, change.loved)) {
            is InamiResult.Error -> queue.sendLater()
            else -> queue.remove(change)
        }
    }

    private suspend fun songFor(id: Long): Song? {
        val playback = playerController.state.value
        return playback.currentSong?.takeIf { it.id == id }
            ?: playback.queue.firstOrNull { it.id == id }
            ?: runCatching { music.get().getSong(id) }.getOrNull()
    }

    private companion object {
        const val MaxChangesPerBatch = 5
        const val SettleMs = 10_000L
    }
}
