package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.data.MusicServerLogin
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.servers.MusicServerStore
import com.tanos.inami.data.servers.UnsentServerPlays
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerArtist
import com.tanos.inami.model.ServerPage
import com.tanos.inami.model.ServerPlaylist
import com.tanos.inami.model.ServerSearchResult
import com.tanos.inami.model.ServerSong
import com.tanos.inami.model.StreamSource
import com.tanos.inami.network.servers.MusicServerApi
import com.tanos.inami.network.servers.MusicServerConnection
import com.tanos.inami.network.servers.MusicServerHttp
import com.tanos.inami.network.servers.MusicServerSignIn
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

@Singleton
internal class MusicServerRepositoryImpl @Inject constructor(
    private val store: MusicServerStore,
    private val http: MusicServerHttp,
    private val signIn: MusicServerSignIn,
    private val downloads: DownloadRepository,
    private val downloadFolder: DownloadFolderAccess,
    @ApplicationScope scope: CoroutineScope,
    private val unsentPlays: UnsentServerPlays,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : MusicServerRepository {

    override val servers: StateFlow<List<MusicServer>?> = store.connections
        .map { connections -> connections?.map { it.toServer() } }
        .stateIn(scope, SharingStarted.Eagerly, store.connections.value?.map { it.toServer() })

    override suspend fun signIn(login: MusicServerLogin): MusicServer = withContext(ioDispatcher) {
        signIn.signIn(login).also(store::put).toServer()
    }

    override suspend fun remove(serverId: String) = withContext(ioDispatcher) { store.remove(serverId) }

    override suspend fun albums(serverId: String, order: ServerAlbumOrder, offset: Int): ServerPage<ServerAlbum> =
        ask(serverId) { albums(order, offset, PAGE_SIZE) }

    override suspend fun artists(serverId: String, offset: Int): ServerPage<ServerArtist> =
        ask(serverId) { artists(offset, PAGE_SIZE) }

    override suspend fun playlists(serverId: String): List<ServerPlaylist> = ask(serverId) { playlists() }

    override suspend fun songs(serverId: String, offset: Int): ServerPage<ServerSong> =
        ask(serverId) { songs(offset, PAGE_SIZE) }

    override suspend fun randomSongs(serverId: String): List<ServerSong> = ask(serverId) { randomSongs(RANDOM_SONGS) }

    override suspend fun albumSongs(serverId: String, albumId: String): List<ServerSong> =
        ask(serverId) { albumSongs(albumId) }

    override suspend fun artistAlbums(serverId: String, artistId: String): List<ServerAlbum> =
        ask(serverId) { artistAlbums(artistId) }

    override suspend fun artistSongs(serverId: String, artistId: String, name: String): List<ServerSong> =
        ask(serverId) { artistSongs(artistId, name) }

    override suspend fun playlistSongs(serverId: String, playlistId: String): List<ServerSong> =
        ask(serverId) { playlistSongs(playlistId) }

    override suspend fun search(serverId: String, query: String): ServerSearchResult =
        ask(serverId) { search(query, SEARCH_SONGS) }

    override suspend fun download(songs: List<ServerSong>): Int = withContext(ioDispatcher) {
        val folder = downloadFolder.usableFolder() ?: throw MusicServerException(MusicServerFailure.NO_DOWNLOAD_FOLDER)
        songs.forEach { song ->
            downloads.enqueueOnce(
                DownloadRequest(
                    track = RemoteTrack(
                        sourceId = song.uri,
                        sourceUrl = song.uri,
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        durationMs = song.durationMs,
                        thumbnailUrl = song.coverUri,
                        backend = StreamSource.SERVER,
                    ),
                    // The original file is saved as it is, so no format applies.
                    format = DownloadFormat.FLAC,
                    destTreeUri = folder,
                    embedThumbnail = false,
                ),
            )
        }
        songs.size
    }

    override suspend fun reportPlayed(songUri: String, playedAtSec: Long) {
        val target = MusicServerUris.parse(songUri)?.takeIf { it.part == MusicServerUris.Part.SONG } ?: return
        try {
            ask(target.serverId) { reportPlayed(target.id, playedAtSec) }
        } catch (error: MusicServerException) {
            Log.i(TAG, "The server wasn't told about a play: ${error.failure}")
            if (error.failure != MusicServerFailure.REMOVED && error.failure != MusicServerFailure.NOT_FOUND) {
                withContext(ioDispatcher) { unsentPlays.add(UnsentServerPlays.Play(songUri, playedAtSec)) }
            }
            return
        }
        sendUnsentPlays(target.serverId)
    }

    private suspend fun sendUnsentPlays(serverId: String) {
        withContext(ioDispatcher) { unsentPlays.all() }.forEach { play ->
            val target = MusicServerUris.parse(play.songUri)?.takeIf { it.serverId == serverId } ?: return@forEach
            try {
                ask(serverId) { reportPlayed(target.id, play.playedAtSec) }
            } catch (error: MusicServerException) {
                if (error.failure != MusicServerFailure.NOT_FOUND) return
            }
            unsentPlays.remove(play)
        }
    }

    private suspend fun <T> ask(serverId: String, call: suspend MusicServerApi.() -> T): T = withContext(ioDispatcher) {
        val connection = store.find(serverId) ?: throw MusicServerException(MusicServerFailure.REMOVED)
        try {
            MusicServerApi.of(http, connection).call()
        } catch (error: MusicServerException) {
            if (error.failure == MusicServerFailure.SIGN_IN_AGAIN) store.onRejected(connection)
            throw error
        }
    }

    private fun MusicServerConnection.toServer() = MusicServer(id, kind, name, url, username, needsSignIn)

    private companion object {
        const val TAG = "MusicServers"
        const val PAGE_SIZE = 200
        const val RANDOM_SONGS = 300
        const val SEARCH_SONGS = 60
    }
}
