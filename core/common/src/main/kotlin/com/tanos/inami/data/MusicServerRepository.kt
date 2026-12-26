package com.tanos.inami.data

import com.tanos.inami.common.UserFacingException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerArtist
import com.tanos.inami.model.ServerPage
import com.tanos.inami.model.ServerPlaylist
import com.tanos.inami.model.ServerSearchResult
import com.tanos.inami.model.ServerSong
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.flow.StateFlow

/** The user's own Subsonic and Jellyfin servers. Every call that fails throws a [MusicServerException]. */
interface MusicServerRepository {
    /** Null until the saved servers have been read. */
    val servers: StateFlow<List<MusicServer>?>

    /**
     * Finds out what answers at [MusicServerLogin.address] and signs in. A server that only speaks plain HTTP fails
     * with [MusicServerFailure.NOT_ENCRYPTED] before the password is sent, until the user allows it.
     */
    suspend fun signIn(login: MusicServerLogin): MusicServer

    suspend fun remove(serverId: String)

    suspend fun albums(serverId: String, order: ServerAlbumOrder, offset: Int): ServerPage<ServerAlbum>

    suspend fun artists(serverId: String, offset: Int): ServerPage<ServerArtist>

    suspend fun playlists(serverId: String): List<ServerPlaylist>

    suspend fun songs(serverId: String, offset: Int): ServerPage<ServerSong>

    suspend fun randomSongs(serverId: String): List<ServerSong>

    suspend fun albumSongs(serverId: String, albumId: String): List<ServerSong>

    suspend fun artistAlbums(serverId: String, artistId: String): List<ServerAlbum>

    /** Every song by the artist, also those outside their own albums. */
    suspend fun artistSongs(serverId: String, artistId: String, name: String): List<ServerSong>

    suspend fun playlistSongs(serverId: String, playlistId: String): List<ServerSong>

    suspend fun search(serverId: String, query: String): ServerSearchResult

    /** Saves the original files into the download folder; returns how many were queued. */
    suspend fun download(songs: List<ServerSong>): Int

    /** Tells the server that one of its songs was played to the end. Songs from elsewhere are ignored. */
    suspend fun reportPlayed(songUri: String, playedAtSec: Long)
}

data class MusicServerLogin(
    val address: String,
    val username: String,
    val password: String,
    val allowUnencrypted: Boolean = false,
    /** The server this sign-in replaces, so likes and playlists keep working after its address changed. */
    val replacesServerId: String? = null,
) {
    override fun toString(): String = "MusicServerLogin(address=$address)"
}

enum class MusicServerFailure(val message: String) {
    OFFLINE_MODE("Offline mode is on. Turn it off in Settings › Data & offline to reach your server."),
    BAD_ADDRESS("That isn't a server address. Try something like 192.168.1.20:4533 or music.example.com."),
    UNREACHABLE("Can't reach the server. Check that it is running and that this phone is on its network."),
    TIMEOUT("The server took too long to answer. Check your connection and try again."),
    UNTRUSTED_CERTIFICATE("This server's certificate isn't trusted by your phone, so Inami didn't connect."),
    NOT_ENCRYPTED("This server only offers an unencrypted connection."),
    NOT_ENCRYPTED_PUBLIC("Unencrypted servers only work inside your own network. Use an https:// address over the internet."),
    NOT_A_MUSIC_SERVER("Something answered at this address, but it isn't a Subsonic or Jellyfin server."),
    WRONG_PASSWORD("Wrong username or password."),
    SIGN_IN_AGAIN("The server no longer accepts this sign-in. Sign in again."),
    NOT_ALLOWED("Your account on this server isn't allowed to do that."),
    NOT_FOUND("This is no longer on the server."),
    REMOVED("This song's server isn't in Inami anymore. Add the server again to play it."),
    SERVER("The server ran into a problem."),
    BAD_RESPONSE("The server sent a reply Inami couldn't read."),
    NO_DOWNLOAD_FOLDER("Choose a download folder to save songs from your server."),
}

class MusicServerException(
    val failure: MusicServerFailure,
    cause: Throwable? = null,
    detail: String? = null,
) : UserFacingException(detail ?: failure.message, cause)

fun ServerSong.toSpec(): MediaItemSpec = MediaItemSpec(
    id = uri,
    uri = uri,
    title = title,
    artist = artist,
    album = album,
    artworkUri = coverUri,
    source = SongSource.STREAM,
    sourceUrl = uri,
    sourceBackend = StreamSource.SERVER.name,
    durationMs = durationMs,
    metadataPolished = true,
)

/** [ServerSong] as the player knows it; the id is the one its queue item gets. */
fun ServerSong.toSong(): Song = Song(
    id = uri.hashCode().toLong(),
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber,
    artworkUri = coverUri,
    sourceUri = uri,
    source = SongSource.STREAM,
    streamSourceUrl = uri,
    streamSourceBackend = StreamSource.SERVER,
    sizeBytes = sizeBytes,
    discNumber = discNumber,
)
