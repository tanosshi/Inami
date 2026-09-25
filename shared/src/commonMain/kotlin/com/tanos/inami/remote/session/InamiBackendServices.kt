package com.tanos.inami.remote.session

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.HomeStatsRepository
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.Lyrics
import com.tanos.inami.remote.backend.RemoteArtworkFileStore
import com.tanos.inami.remote.backend.RemoteArtworkRepository
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteBackendException
import com.tanos.inami.remote.backend.RemoteDomainMapper
import com.tanos.inami.remote.backend.RemoteFavoritesRepository
import com.tanos.inami.remote.backend.RemoteHomeStatsRepository
import com.tanos.inami.remote.backend.RemoteLyricsRepository
import com.tanos.inami.remote.backend.RemoteMusicRepository
import com.tanos.inami.remote.backend.RemotePlaylistRepository
import com.tanos.inami.remote.backend.player.RemotePlayerController
import com.tanos.inami.remote.protocol.RemoteCapabilities
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.protocol.RemotePlaybackSnapshot
import com.tanos.inami.remote.transport.RemoteResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Everything the shared UI needs from one backend (FOCUS §9, §24). The session manager publishes
 * exactly one instance at a time; switching replaces the whole set, so no screen can mix devices.
 */
interface InamiBackendServices {
    val key: BackendKey
    val playback: PlayerController
    val music: MusicRepository
    val playlists: PlaylistRepository
    val favorites: FavoritesRepository
    val lyrics: LyricsRepository
    val homeStats: HomeStatsRepository

    /** Resolves `inami-remote://` artwork URIs; null for the local backend, whose artwork URIs load directly. */
    val artwork: RemoteArtworkRepository?

    /** What this backend allows; everything for the local device, the host's grants for a Remote device. */
    val capabilities: StateFlow<RemoteCapabilities>
}

/** The existing local services, unchanged. Owned by the app, never released by the session manager. */
class LocalBackendServices(
    override val key: BackendKey.Local,
    override val playback: PlayerController,
    override val music: MusicRepository,
    override val playlists: PlaylistRepository,
    override val favorites: FavoritesRepository,
    override val lyrics: LyricsRepository,
    override val homeStats: HomeStatsRepository,
) : InamiBackendServices {
    override val artwork: RemoteArtworkRepository? get() = null
    override val capabilities: StateFlow<RemoteCapabilities> = MutableStateFlow(LOCAL_CAPABILITIES).asStateFlow()

    companion object {
        val LOCAL_CAPABILITIES = RemoteCapabilities(
            playback = true, queueEditing = true, libraryBrowsing = true, playlistBrowsing = true,
            playlistEditing = true, favoritesEditing = true, metadata = true, metadataEditing = true,
            downloads = true, fileActions = true, history = true, lyrics = true, artwork = true,
            diagnostics = true, volume = true,
        )
    }
}

/**
 * Services for one Remote device, built over its cache and transport. Owned by the session manager
 * for the lifetime of that remote session; [release] stops the player's and statistics' work.
 */
class RemoteBackendServices private constructor(
    val context: RemoteBackendContext,
    override val playback: RemotePlayerController,
    override val music: MusicRepository,
    override val playlists: PlaylistRepository,
    override val favorites: FavoritesRepository,
    override val lyrics: LyricsRepository,
    private val stats: RemoteHomeStatsRepository,
    override val artwork: RemoteArtworkRepository,
) : InamiBackendServices {
    override val key: BackendKey.Remote = BackendKey.Remote(context.deviceId)
    override val homeStats: HomeStatsRepository get() = stats
    override val capabilities: StateFlow<RemoteCapabilities> get() = context.capabilities

    /** Never pauses or stops host playback; only cancels this client's work. */
    fun release() {
        playback.release()
        stats.close()
    }

    /** After [release]: returns once none of this backend's work can still touch the cache. */
    suspend fun awaitReleased() {
        playback.awaitReleased()
        stats.awaitClosed()
    }

    companion object {
        fun create(
            context: RemoteBackendContext,
            artworkFiles: RemoteArtworkFileStore,
            initialPlayback: RemotePlaybackSnapshot?,
            monotonicClockMs: () -> Long,
            targetLanguage: Flow<String> = flowOf(""),
            dispatcher: CoroutineDispatcher = Dispatchers.Default,
        ): RemoteBackendServices {
            val player = RemotePlayerController(
                context,
                initialPlayback,
                monotonicClockMs = monotonicClockMs,
                dispatcher = dispatcher,
            )
            return RemoteBackendServices(
                context = context,
                playback = player,
                music = RemoteMusicRepository(context),
                playlists = RemotePlaylistRepository(context),
                favorites = PlaybackAwareFavoritesRepository(RemoteFavoritesRepository(context), player),
                lyrics = PlaybackAwareLyricsRepository(RemoteLyricsRepository(context, targetLanguage), context, player),
                stats = RemoteHomeStatsRepository(context),
                artwork = RemoteArtworkRepository(context, artworkFiles),
            )
        }
    }
}

/**
 * Songs a device may play but not browse have no cache ID; the player gives them stable negative IDs.
 * Lyrics for those IDs are resolved through the player's host song ID, with the same sharing gate,
 * per-revision caching and offline behaviour as cached songs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PlaybackAwareLyricsRepository(
    private val delegate: LyricsRepository,
    private val context: RemoteBackendContext,
    private val player: RemotePlayerController,
) : LyricsRepository by delegate {
    override fun observeLyrics(songId: Long): Flow<Lyrics> {
        if (songId >= 0) return delegate.observeLyrics(songId)
        return combine(context.capabilities, context.transport.connectionState, player.state) { _, _, _ ->
            player.hostSongId(songId)?.takeIf { allowed() }
        }.distinctUntilChanged().flatMapLatest { hostId ->
            if (hostId == null) {
                flowOf(Lyrics.None)
            } else {
                context.dao.lyrics(context.deviceId, hostId).map { row ->
                    if (!allowed()) return@map Lyrics.None
                    row?.let { RemoteDomainMapper.lyricsDto(it.payload) }?.let { RemoteDomainMapper.lyrics(it) } ?: Lyrics.None
                }
            }
        }
    }

    override suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics> {
        if (songId >= 0) return delegate.load(songId, title, artist, album)
        if (!allowed()) return error(context.deniedCode())
        val hostId = player.hostSongId(songId) ?: return error(RemoteErrorCode.NOT_FOUND)
        val cached = context.dao.lyrics(context.deviceId, hostId).first()
        if (!allowed()) return error(context.deniedCode())
        val cachedLyrics = cached?.let { RemoteDomainMapper.lyricsDto(it.payload) }
        if (cached != null && cached.revision >= 0 && cachedLyrics != null) return InamiResult.Success(RemoteDomainMapper.lyrics(cachedLyrics))
        if (!context.isConnected) {
            return cachedLyrics?.let { InamiResult.Success(RemoteDomainMapper.lyrics(it)) } ?: error(RemoteErrorCode.HOST_OFFLINE)
        }
        val result = context.transport.lyrics(hostId)
        if (!allowed()) return error(context.deniedCode())
        return when (result) {
            is RemoteResult.Success -> {
                context.cache.putLyrics(context.deviceId, result.value)
                if (!allowed()) {
                    context.dao.deleteLyrics(context.deviceId, hostId)
                    return error(context.deniedCode())
                }
                InamiResult.Success(RemoteDomainMapper.lyrics(result.value))
            }
            is RemoteResult.Failure -> when {
                result.code in RemoteBackendContext.ACCESS_DENIED -> error(result.code)
                result.code == RemoteErrorCode.NOT_FOUND -> InamiResult.Success(Lyrics.None)
                cachedLyrics != null -> InamiResult.Success(RemoteDomainMapper.lyrics(cachedLyrics))
                else -> error(result.code)
            }
        }
    }

    private fun allowed(): Boolean = context.canShowShared { it.lyrics }

    private fun error(code: RemoteErrorCode): InamiResult<Lyrics> = InamiResult.Error(RemoteBackendException(code))
}

/** Favourites for playback-only (negative) song IDs go through the player, which knows their host IDs. */
internal class PlaybackAwareFavoritesRepository(
    private val delegate: FavoritesRepository,
    private val player: RemotePlayerController,
) : FavoritesRepository by delegate {
    override fun observeFavorites(): Flow<Set<Long>> =
        combine(delegate.observeFavorites(), player.state) { cached, state ->
            cached + state.favoriteSongIds.filter { it < 0 }
        }.distinctUntilChanged()

    override suspend fun setFavorite(songId: Long, favorite: Boolean) {
        if (songId >= 0) return delegate.setFavorite(songId, favorite)
        if (player.hostSongId(songId) == null) throw RemoteBackendException(RemoteErrorCode.NOT_FOUND)
        player.setFavorite(songId, favorite)
    }

    override suspend fun isFavorite(songId: Long): Boolean =
        if (songId >= 0) delegate.isFavorite(songId) else songId in player.state.value.favoriteSongIds
}
