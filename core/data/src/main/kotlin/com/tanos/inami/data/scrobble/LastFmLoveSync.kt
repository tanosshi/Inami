package com.tanos.inami.data.scrobble

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.Song
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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
 * tapping like and unlike any number of times sends at most one request.
 */
@Singleton
class LastFmLoveSync @Inject constructor(
    private val favorites: Provider<FavoritesRepository>,
    private val music: Provider<MusicRepository>,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val lastFmRepository: Provider<LastFmRepository>,
) {
    private class PendingLove(val lovedBefore: Boolean, val song: Song?, val job: Job)

    private val pending = ConcurrentHashMap<Long, PendingLove>()

    fun attach(scope: CoroutineScope) {
        scope.launch {
            favorites.get().observeFavorites()
                .runningFold(null as Pair<Set<Long>?, Set<Long>>?) { previous, current -> previous?.second to current }
                .collect { change ->
                    val (before, after) = change ?: return@collect
                    if (before == null) return@collect
                    val added = after - before
                    val removed = before - after
                    if (added.isEmpty() && removed.isEmpty() || added.size + removed.size > MaxChangesPerBatch) return@collect
                    added.forEach { id -> schedule(scope, id, loved = true) }
                    removed.forEach { id -> schedule(scope, id, loved = false) }
                }
        }
    }

    private suspend fun schedule(scope: CoroutineScope, id: Long, loved: Boolean) {
        val previous = pending.remove(id)
        previous?.job?.cancel()
        val lovedBefore = previous?.lovedBefore ?: !loved
        // Resolved now: by the time the wait ends the song may have left the queue.
        val song = previous?.song ?: songFor(id)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            delay(SettleMs)
            if (loved != lovedBefore) send(song ?: songFor(id), loved)
        }
        val entry = PendingLove(lovedBefore, song, job)
        pending[id] = entry
        job.invokeOnCompletion { pending.remove(id, entry) }
        job.start()
    }

    private suspend fun send(song: Song?, loved: Boolean) {
        song ?: return
        val settings = settingsRepository.observeSettings().first()
        if (!settings.scrobblingEnabled || !settings.networking.lastFmTrackingEnabled || settings.networking.isOffline) return
        if (LikeAction.LAST_FM_LOVE !in settings.likeActions) return
        lastFmRepository.get().setLoved(song.artist, song.title, loved)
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
