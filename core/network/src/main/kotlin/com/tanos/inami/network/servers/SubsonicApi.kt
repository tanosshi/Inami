package com.tanos.inami.network.servers

import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.MusicServerException
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerArtist
import com.tanos.inami.model.ServerPage
import com.tanos.inami.model.ServerPlaylist
import com.tanos.inami.model.ServerSearchResult
import com.tanos.inami.model.ServerSong
import kotlinx.serialization.json.JsonObject
import okhttp3.Request

internal class SubsonicApi(
    private val http: MusicServerHttp,
    private val connection: MusicServerConnection,
) : MusicServerApi {
    private val parser = SubsonicParser(connection.id)

    override suspend fun albums(order: ServerAlbumOrder, offset: Int, limit: Int): ServerPage<ServerAlbum> {
        val type = if (order == ServerAlbumOrder.NEWEST) "newest" else "alphabeticalByName"
        val albums = get("getAlbumList2", "type" to type, "size" to "$limit", "offset" to "$offset")
            .child("albumList2")?.objects("album").orEmpty()
        return pageOf(albums.mapNotNull(parser::album), albums.size, offset, limit)
    }

    override suspend fun artists(offset: Int, limit: Int): ServerPage<ServerArtist> = ServerPage(
        items = get("getArtists").child("artists")?.objects("index").orEmpty()
            .flatMap { it.objects("artist") }
            .mapNotNull(parser::artist),
        nextOffset = null,
    )

    override suspend fun playlists(): List<ServerPlaylist> =
        get("getPlaylists").child("playlists")?.objects("playlist").orEmpty().mapNotNull(parser::playlist)

    /** An empty search lists everything on servers with the OpenSubsonic rules, and nothing on the rest. */
    override suspend fun songs(offset: Int, limit: Int): ServerPage<ServerSong> {
        val songs = searchFor("", artists = 0, albums = 0, songs = limit, songOffset = offset)?.objects("song").orEmpty()
        return pageOf(songs.mapNotNull(parser::song), songs.size, offset, limit)
    }

    override suspend fun randomSongs(limit: Int): List<ServerSong> =
        get("getRandomSongs", "size" to "$limit").child("randomSongs")?.objects("song").orEmpty().mapNotNull(parser::song)

    override suspend fun albumSongs(albumId: String): List<ServerSong> =
        get("getAlbum", "id" to albumId).child("album")?.objects("song").orEmpty().mapNotNull(parser::song)

    override suspend fun artistAlbums(artistId: String): List<ServerAlbum> =
        get("getArtist", "id" to artistId).child("artist")?.objects("album").orEmpty().mapNotNull(parser::album)

    /** There is no call for an artist's songs, and one call per album adds up. A search by name finds them at once. */
    override suspend fun artistSongs(artistId: String, name: String): List<ServerSong> {
        val found = searchFor(name, artists = 0, albums = 0, songs = ARTIST_SONGS)?.objects("song").orEmpty()
            .filter { it.isBy(artistId, name) }
            .mapNotNull(parser::song)
        return found.ifEmpty { artistAlbums(artistId).take(ARTIST_ALBUMS).flatMap { albumSongs(it.id) } }
            .sortedWith(compareBy(ServerSong::album, ServerSong::discNumber, ServerSong::trackNumber))
    }

    private fun JsonObject.isBy(artistId: String, name: String): Boolean =
        string("artistId") == artistId || string("artist").equals(name, ignoreCase = true) ||
            (objects("artists") + objects("albumArtists")).any { it.string("id") == artistId }

    override suspend fun playlistSongs(playlistId: String): List<ServerSong> =
        get("getPlaylist", "id" to playlistId).child("playlist")?.objects("entry").orEmpty().mapNotNull(parser::song)

    override suspend fun search(query: String, limit: Int): ServerSearchResult {
        val result = searchFor(query, artists = SEARCH_GROUP, albums = SEARCH_GROUP, songs = limit) ?: return ServerSearchResult()
        return ServerSearchResult(
            artists = result.objects("artist").mapNotNull(parser::artist),
            albums = result.objects("album").mapNotNull(parser::album),
            songs = result.objects("song").mapNotNull(parser::song),
        )
    }

    override suspend fun song(songId: String): ServerSong =
        get("getSong", "id" to songId).child("song")?.let(parser::song)
            ?: throw MusicServerException(MusicServerFailure.NOT_FOUND)

    override suspend fun reportPlayed(songId: String, playedAtSec: Long) {
        get("scrobble", "id" to songId, "time" to "${playedAtSec * 1_000}", "submission" to "true")
    }

    private suspend fun searchFor(query: String, artists: Int, albums: Int, songs: Int, songOffset: Int = 0): JsonObject? = get(
        "search3",
        "query" to query,
        "artistCount" to "$artists",
        "albumCount" to "$albums",
        "songCount" to "$songs",
        "songOffset" to "$songOffset",
    ).child("searchResult3")

    private suspend fun get(endpoint: String, vararg parameters: Pair<String, String>): JsonObject {
        val url = subsonicUrl(connection.baseUrl, endpoint, connection.username, connection.credential, parameters.toList())
        return subsonicResponse(http.call(Request.Builder().url(url).build()), signingIn = false)
    }

    private companion object {
        const val SEARCH_GROUP = 12
        const val ARTIST_SONGS = 500
        const val ARTIST_ALBUMS = 20
    }
}

/** The content of a Subsonic answer; errors arrive with HTTP 200 inside it. */
internal fun subsonicResponse(answer: MusicServerHttp.Answer, signingIn: Boolean): JsonObject {
    val content = answer.jsonOrNull()?.child("subsonic-response") ?: throw MusicServerException(
        when (answer.code) {
            200 -> MusicServerFailure.BAD_RESPONSE
            401, 403 -> MusicServerFailure.NOT_ALLOWED
            404, 410, 501 -> MusicServerFailure.NOT_FOUND
            else -> MusicServerFailure.SERVER
        },
    )
    if (content.string("status") == "ok") return content
    val error = content.child("error")
    throw SubsonicError(error?.int("code"), signingIn).toException()
}

internal class SubsonicError(val code: Int?, private val signingIn: Boolean) {
    fun toException() = MusicServerException(subsonicFailure(code, signingIn), cause = Code(code))

    /** Keeps the server's own number for the one case that has a second way in. */
    class Code(val value: Int?) : Exception("Subsonic error $value")
}

internal class SubsonicParser(private val serverId: String) {
    fun song(json: JsonObject): ServerSong? {
        val id = json.string("id") ?: return null
        if (json.string("isDir") == "true" || json.string("type") == "video") return null
        val artist = json.string("displayArtist") ?: json.string("artist") ?: UNKNOWN_ARTIST
        return ServerSong(
            id = id,
            uri = MusicServerUris.song(serverId, id),
            title = json.string("title") ?: json.string("path")?.substringAfterLast('/') ?: return null,
            artist = artist,
            album = json.string("album").orEmpty(),
            albumArtist = json.string("displayAlbumArtist") ?: artist,
            trackNumber = json.int("track") ?: 0,
            discNumber = json.int("discNumber") ?: 0,
            durationMs = (json.long("duration") ?: 0L) * 1_000,
            coverUri = json.cover(),
            fileExtension = json.string("suffix")?.lowercase(),
            sizeBytes = json.long("size") ?: 0L,
            genre = json.string("genre"),
            year = json.int("year")?.takeIf { it > 0 } ?: 0,
            bitrate = json.int("bitRate")?.takeIf { it > 0 }?.times(1_000),
            sampleRate = json.int("samplingRate")?.takeIf { it > 0 },
            mimeType = json.string("contentType"),
        )
    }

    fun album(json: JsonObject): ServerAlbum? = ServerAlbum(
        id = json.string("id") ?: return null,
        name = json.string("name") ?: json.string("album") ?: json.string("title") ?: return null,
        artist = json.string("displayArtist") ?: json.string("artist") ?: UNKNOWN_ARTIST,
        coverUri = json.cover(),
        songCount = json.int("songCount") ?: 0,
        year = json.int("year")?.takeIf { it > 0 },
    )

    fun artist(json: JsonObject): ServerArtist? = ServerArtist(
        id = json.string("id") ?: return null,
        name = json.string("name") ?: return null,
        coverUri = json.cover(),
        albumCount = json.int("albumCount") ?: 0,
    )

    fun playlist(json: JsonObject): ServerPlaylist? = ServerPlaylist(
        id = json.string("id") ?: return null,
        name = json.string("name") ?: return null,
        coverUri = json.cover(),
        songCount = json.int("songCount") ?: 0,
    )

    private fun JsonObject.cover(): String? = string("coverArt")?.let { MusicServerUris.cover(serverId, it) }
}
