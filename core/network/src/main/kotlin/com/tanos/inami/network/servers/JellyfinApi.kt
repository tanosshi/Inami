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
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal class JellyfinApi(
    private val http: MusicServerHttp,
    private val connection: MusicServerConnection,
) : MusicServerApi {
    private val parser = JellyfinParser(connection.id)
    private val userId = (connection.credential as MusicServerCredential.JellyfinToken).userId

    override suspend fun albums(order: ServerAlbumOrder, offset: Int, limit: Int): ServerPage<ServerAlbum> {
        val sort = if (order == ServerAlbumOrder.NEWEST) {
            listOf("sortBy" to "DateCreated,SortName", "sortOrder" to "Descending,Ascending")
        } else {
            listOf("sortBy" to "SortName", "sortOrder" to "Ascending")
        }
        return items("MusicAlbum", parser::album, offset, limit, sort + ALBUM_FIELDS)
    }

    override suspend fun artists(offset: Int, limit: Int): ServerPage<ServerArtist> {
        val found = get("Artists/AlbumArtists", paging(offset, limit) + ("sortBy" to "SortName")).objects("Items")
        return pageOf(found.mapNotNull(parser::artist), found.size, offset, limit)
    }

    override suspend fun playlists(): List<ServerPlaylist> = items(
        "Playlist", parser::playlist, 0, MAX_PLAYLISTS, listOf("sortBy" to "SortName", "fields" to "ChildCount"),
    ).items

    override suspend fun songs(offset: Int, limit: Int): ServerPage<ServerSong> =
        items("Audio", parser::song, offset, limit, listOf("sortBy" to "SortName", "fields" to "Genres"))

    override suspend fun randomSongs(limit: Int): List<ServerSong> =
        items("Audio", parser::song, 0, limit, listOf("sortBy" to "Random")).items

    override suspend fun albumSongs(albumId: String): List<ServerSong> {
        val songs = items(
            "Audio", parser::song, 0, MAX_SONGS,
            listOf("parentId" to albumId.substringBefore(TAG_SEPARATOR), "sortBy" to "ParentIndexNumber,IndexNumber,SortName"),
        ).items
        return if (TAG_SEPARATOR in albumId) songs.filter { it.album == albumId.substringAfter(TAG_SEPARATOR) } else songs
    }

    /**
     * Jellyfin makes one album out of a folder of loose songs, named after one of them and credited to every artist in it.
     * The albums therefore come from what the artist's songs say themselves.
     */
    override suspend fun artistAlbums(artistId: String): List<ServerAlbum> = parser.albumsOf(
        artistId,
        get("Items", paging(0, MAX_SONGS) + listOf("includeItemTypes" to "Audio", "recursive" to "true", "albumArtistIds" to artistId))
            .objects("Items"),
    )

    override suspend fun artistSongs(artistId: String, name: String): List<ServerSong> = items(
        "Audio", parser::song, 0, MAX_SONGS,
        listOf("artistIds" to artistId, "sortBy" to "Album,ParentIndexNumber,IndexNumber,SortName"),
    ).items

    override suspend fun playlistSongs(playlistId: String): List<ServerSong> =
        get("Playlists/$playlistId/Items", listOf("userId" to userId)).objects("Items").mapNotNull(parser::song)

    override suspend fun search(query: String, limit: Int): ServerSearchResult = coroutineScope {
        val term = listOf("searchTerm" to query)
        val artists = async { get("Artists", paging(0, SEARCH_GROUP) + term).objects("Items").mapNotNull(parser::artist) }
        val albums = async { items("MusicAlbum", parser::album, 0, SEARCH_GROUP, term + ALBUM_FIELDS).items }
        val songs = async { items("Audio", parser::song, 0, limit, term).items }
        ServerSearchResult(artists.await(), albums.await(), songs.await())
    }

    override suspend fun song(songId: String): ServerSong =
        get("Items", listOf("userId" to userId, "ids" to songId, "fields" to "MediaSources"))
            .objects("Items").firstNotNullOfOrNull(parser::song)
            ?: throw MusicServerException(MusicServerFailure.NOT_FOUND)

    override suspend fun reportPlayed(songId: String, playedAtSec: Long) {
        val played = listOf("datePlayed" to Instant.ofEpochSecond(playedAtSec).toString())
        val answer = request("UserPlayedItems/$songId", played + ("userId" to userId), post = true)
        // Servers before 10.9 have the same call under the user's own address.
        if (answer.code == 404) checked(request("Users/$userId/PlayedItems/$songId", played, post = true)) else checked(answer)
    }

    private suspend fun <T> items(
        type: String,
        parse: (JsonObject) -> T?,
        offset: Int,
        limit: Int,
        parameters: List<Pair<String, String?>>,
    ): ServerPage<T> {
        val found = get("Items", paging(offset, limit) + listOf("includeItemTypes" to type, "recursive" to "true") + parameters).objects("Items")
        return pageOf(found.mapNotNull(parse), found.size, offset, limit)
    }

    private fun paging(offset: Int, limit: Int) =
        listOf("userId" to userId, "startIndex" to "$offset", "limit" to "$limit", "enableTotalRecordCount" to "false")

    private suspend fun get(path: String, parameters: List<Pair<String, String?>>): JsonObject = checked(request(path, parameters)).json()

    private suspend fun request(path: String, parameters: List<Pair<String, String?>>, post: Boolean = false): MusicServerHttp.Answer =
        http.call(
            Request.Builder()
                .url(jellyfinUrl(connection.baseUrl, path, parameters))
                .authorized(connection.credential)
                .apply { if (post) post(ByteArray(0).toRequestBody()) }
                .build(),
        )

    private fun checked(answer: MusicServerHttp.Answer): MusicServerHttp.Answer {
        val failure = when (answer.code) {
            in 200..299 -> return answer
            401 -> MusicServerFailure.SIGN_IN_AGAIN
            403 -> MusicServerFailure.NOT_ALLOWED
            404 -> MusicServerFailure.NOT_FOUND
            in 300..399 -> MusicServerFailure.BAD_RESPONSE
            else -> MusicServerFailure.SERVER
        }
        throw MusicServerException(failure)
    }

    private companion object {
        const val SEARCH_GROUP = 12
        const val MAX_PLAYLISTS = 1_000
        const val MAX_SONGS = 2_000
        val ALBUM_FIELDS = listOf("fields" to "ChildCount")
    }
}

/** Between the id of an album and the album name its songs must carry. Jellyfin's ids are plain hex. */
private const val TAG_SEPARATOR = '/'

internal class JellyfinParser(private val serverId: String) {
    /** The albums that [songs] by [artistId] name, newest first. */
    fun albumsOf(artistId: String, songs: List<JsonObject>): List<ServerAlbum> = songs
        .filter { song -> song.objects("AlbumArtists").any { it.string("Id") == artistId } }
        .mapNotNull { json -> json.string("AlbumId")?.let { albumId -> song(json)?.let { albumId to it } } }
        .filter { (_, song) -> song.album.isNotBlank() }
        .groupBy({ (albumId, song) -> "$albumId$TAG_SEPARATOR${song.album}" }, { it.second })
        .map { (id, tracks) ->
            ServerAlbum(
                id = id,
                name = tracks.first().album,
                artist = tracks.first().albumArtist,
                coverUri = tracks.firstNotNullOfOrNull(ServerSong::coverUri),
                songCount = tracks.size,
                year = tracks.maxOf(ServerSong::year).takeIf { it > 0 },
            )
        }
        .sortedWith(compareByDescending<ServerAlbum> { it.year ?: 0 }.thenBy(String.CASE_INSENSITIVE_ORDER, ServerAlbum::name))

    fun song(json: JsonObject): ServerSong? {
        if (json.string("Type").let { it != null && it != "Audio" }) return null
        val id = json.string("Id") ?: return null
        val artist = json.strings("Artists").joinToString(", ").ifEmpty { json.string("AlbumArtist") ?: UNKNOWN_ARTIST }
        val source = json.objects("MediaSources").firstOrNull()
        return ServerSong(
            id = id,
            uri = MusicServerUris.song(serverId, id),
            title = json.string("Name") ?: return null,
            artist = artist,
            album = json.string("Album").orEmpty(),
            albumArtist = json.string("AlbumArtist") ?: artist,
            trackNumber = json.int("IndexNumber") ?: 0,
            discNumber = json.int("ParentIndexNumber") ?: 0,
            durationMs = json.durationMs(),
            coverUri = when {
                json.hasCover() -> cover(id)
                json.string("AlbumPrimaryImageTag") != null -> json.string("AlbumId")?.let(::cover)
                else -> null
            },
            // The path keeps the real ending; the container can be a list such as "mov,mp4,m4a".
            fileExtension = source?.string("Path")?.substringAfterLast('/')?.substringAfterLast('\\')
                ?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 2..5 }
                ?: source?.string("Container")?.substringBefore(',')?.lowercase(),
            sizeBytes = source?.long("Size") ?: 0L,
            genre = json.strings("Genres").joinToString(";").ifEmpty { null },
            year = json.int("ProductionYear")?.takeIf { it > 0 } ?: 0,
        )
    }

    fun album(json: JsonObject): ServerAlbum? {
        val id = json.string("Id") ?: return null
        return ServerAlbum(
            id = id,
            name = json.string("Name") ?: return null,
            artist = json.string("AlbumArtist") ?: json.strings("Artists").joinToString(", ").ifEmpty { UNKNOWN_ARTIST },
            coverUri = if (json.hasCover()) cover(id) else null,
            songCount = json.int("ChildCount") ?: 0,
            year = json.int("ProductionYear"),
        )
    }

    fun artist(json: JsonObject): ServerArtist? {
        val id = json.string("Id") ?: return null
        return ServerArtist(id, json.string("Name") ?: return null, if (json.hasCover()) cover(id) else null)
    }

    fun playlist(json: JsonObject): ServerPlaylist? {
        val id = json.string("Id") ?: return null
        if (json.string("MediaType").let { it != null && it != "Audio" && it != "Unknown" }) return null
        return ServerPlaylist(id, json.string("Name") ?: return null, if (json.hasCover()) cover(id) else null, json.int("ChildCount") ?: 0)
    }

    private fun JsonObject.durationMs(): Long = (long("RunTimeTicks") ?: 0L) / TICKS_PER_MS

    private fun JsonObject.hasCover(): Boolean = child("ImageTags")?.string("Primary") != null

    private fun cover(id: String): String = MusicServerUris.cover(serverId, id)

    private companion object {
        const val TICKS_PER_MS = 10_000L
    }
}
