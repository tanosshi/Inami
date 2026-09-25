package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.PlaybackSourceResolver
import com.tanos.inami.data.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Play here (D1): this device's own player, playing another device's library. Remote songs play only through
 * [resolver]; favourites go to the other device, gated by its permissions; plays go back to it through
 * [reporter]. It never sends a player command to the other device, and it never stops this device's
 * player when the session ends: the app owns that player.
 */
class PlayHerePlaybackController(
    private val local: PlayerController,
    private val favorites: FavoritesRepository,
    resolver: PlaybackSourceResolver,
    private val reporter: RemotePlayReporter,
    private val scope: CoroutineScope,
) : PlayerController by local {
    init {
        local.setRemoteSourceResolver(resolver)
    }

    override fun setFavorite(mediaId: Long, favorite: Boolean) {
        scope.launch { runCatching { favorites.setFavorite(mediaId, favorite) } }
    }

    /** Only this session's hooks end; whatever is playing keeps playing (FOCUS §10). */
    override fun release() {
        local.setRemoteSourceResolver(null)
        reporter.close()
        scope.cancel()
    }
}
