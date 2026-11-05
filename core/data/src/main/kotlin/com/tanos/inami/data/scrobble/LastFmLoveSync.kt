package com.tanos.inami.data.scrobble

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.Song
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.launch

/**
 * Mirrors likes to Last.fm's loved tracks while scrobbling is on and the like button is set to love. Only individual changes are sent; a
 * large batch (a favourites import or restore) is assumed not to be a listener's intent and skipped.
 */
@Singleton
class LastFmLoveSync @Inject constructor(
    private val favorites: Provider<FavoritesRepository>,
    private val music: Provider<MusicRepository>,
    private val playerController: PlayerController,
    private val settingsRepository: SettingsRepository,
    private val lastFmRepository: Provider<LastFmRepository>,
) {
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
                    val settings = settingsRepository.observeSettings().first()
                    if (!settings.scrobblingEnabled || !settings.networking.lastFmTrackingEnabled || settings.networking.isOffline) return@collect
                    if (com.tanos.inami.model.LikeAction.LAST_FM_LOVE !in settings.likeActions) return@collect
                    added.forEach { id -> songFor(id)?.let { lastFmRepository.get().setLoved(it.artist, it.title, loved = true) } }
                    removed.forEach { id -> songFor(id)?.let { lastFmRepository.get().setLoved(it.artist, it.title, loved = false) } }
                }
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
    }
}
