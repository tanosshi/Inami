package com.tanos.inami.data

import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

/** The online accounts playlists sync with. A playlist's id tells which account it belongs to. */
@Singleton
class OnlineAccounts @Inject constructor(
    private val youtubeMusic: YouTubeMusicRepository,
    private val spotify: SpotifyRepository,
) {
    val connections: Flow<AccountConnections> = combine(youtubeMusic.connection, spotify.connection, ::AccountConnections)

    val current: AccountConnections get() = AccountConnections(youtubeMusic.connection.value, spotify.connection.value)

    fun of(service: OnlineService): PlaylistAccount = when (service) {
        OnlineService.YOUTUBE_MUSIC -> youtubeMusic
        OnlineService.SPOTIFY -> spotify
    }

    fun ofPlaylist(remotePlaylistId: String): PlaylistAccount = of(OnlineService.ofPlaylist(remotePlaylistId))

    /** Reloads the playlists of every account that is signed in; [connections] shows how it went. */
    suspend fun refreshLibraries() {
        coroutineScope {
            OnlineService.entries
                .filter { current[it] != YouTubeMusicConnection.Disconnected }
                .map { async { of(it).refreshLibrary() } }
                .awaitAll()
        }
    }

    suspend fun findRecording(service: OnlineService, title: String, artist: String, durationMs: Long): Result<RemoteTrack?> =
        when (service) {
            OnlineService.YOUTUBE_MUSIC -> youtubeMusic.findRecording(title, artist, durationMs)
            OnlineService.SPOTIFY -> spotify.findRecording(title, artist, durationMs)
        }
}

data class AccountConnections(
    val youtubeMusic: YouTubeMusicConnection = YouTubeMusicConnection.Disconnected,
    val spotify: YouTubeMusicConnection = YouTubeMusicConnection.Disconnected,
) {
    operator fun get(service: OnlineService): YouTubeMusicConnection = when (service) {
        OnlineService.YOUTUBE_MUSIC -> youtubeMusic
        OnlineService.SPOTIFY -> spotify
    }

    fun library(service: OnlineService): YouTubeMusicLibrary? = (get(service) as? YouTubeMusicConnection.Connected)?.library

    val playlists: List<YouTubeMusicPlaylist> get() = OnlineService.entries.flatMap { library(it)?.playlists.orEmpty() }

    fun merged(): YouTubeMusicConnection {
        val all = listOf(youtubeMusic, spotify)
        val connected = all.filterIsInstance<YouTubeMusicConnection.Connected>()
        return when {
            connected.size == 1 -> connected.single()
                .copy(isRefreshing = connected.single().isRefreshing || YouTubeMusicConnection.Loading in all)
            connected.isNotEmpty() -> YouTubeMusicConnection.Connected(
                library = YouTubeMusicLibrary(playlists),
                isRefreshing = connected.any { it.isRefreshing },
                refreshError = connected.firstNotNullOfOrNull { it.refreshError },
                lastSuccessfulUpdateMillis = connected.minOf { it.lastSuccessfulUpdateMillis },
            )
            YouTubeMusicConnection.Loading in all -> YouTubeMusicConnection.Loading
            else -> all.firstOrNull { it is YouTubeMusicConnection.Error } ?: YouTubeMusicConnection.Disconnected
        }
    }
}
