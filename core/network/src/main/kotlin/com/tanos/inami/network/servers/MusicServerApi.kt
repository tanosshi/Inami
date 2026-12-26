package com.tanos.inami.network.servers

import com.tanos.inami.model.MusicServerKind
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerArtist
import com.tanos.inami.model.ServerPage
import com.tanos.inami.model.ServerPlaylist
import com.tanos.inami.model.ServerSearchResult
import com.tanos.inami.model.ServerSong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What Inami needs from a server, whichever interface it speaks. */
interface MusicServerApi {
    suspend fun albums(order: ServerAlbumOrder, offset: Int, limit: Int): ServerPage<ServerAlbum>
    suspend fun artists(offset: Int, limit: Int): ServerPage<ServerArtist>
    suspend fun playlists(): List<ServerPlaylist>
    suspend fun songs(offset: Int, limit: Int): ServerPage<ServerSong>
    suspend fun randomSongs(limit: Int): List<ServerSong>
    suspend fun albumSongs(albumId: String): List<ServerSong>
    suspend fun artistAlbums(artistId: String): List<ServerAlbum>
    suspend fun artistSongs(artistId: String, name: String): List<ServerSong>
    suspend fun playlistSongs(playlistId: String): List<ServerSong>
    suspend fun search(query: String, limit: Int): ServerSearchResult

    /** One song with its file's type and size, which the lists may leave out. */
    suspend fun song(songId: String): ServerSong
    suspend fun reportPlayed(songId: String, playedAtSec: Long)

    companion object {
        fun of(http: MusicServerHttp, connection: MusicServerConnection): MusicServerApi = when (connection.kind) {
            MusicServerKind.SUBSONIC -> SubsonicApi(http, connection)
            MusicServerKind.JELLYFIN -> JellyfinApi(http, connection)
        }
    }
}

internal fun JsonObject.string(name: String): String? =
    (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)

internal fun JsonObject.int(name: String): Int? = string(name)?.toDoubleOrNull()?.toInt()

internal fun JsonObject.long(name: String): Long? = string(name)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }

internal fun JsonObject.child(name: String): JsonObject? = this[name] as? JsonObject

/** Some servers write a list with one entry as that entry alone. */
internal fun JsonObject.objects(name: String): List<JsonObject> = when (val value: JsonElement? = this[name]) {
    is JsonArray -> value.mapNotNull { it as? JsonObject }
    is JsonObject -> listOf(value)
    else -> emptyList()
}

internal fun JsonObject.strings(name: String): List<String> =
    (this[name] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }.orEmpty()

internal fun <T> pageOf(items: List<T>, received: Int, offset: Int, limit: Int): ServerPage<T> =
    ServerPage(items, nextOffset = (offset + received).takeIf { received >= limit })

internal const val UNKNOWN_ARTIST = "Unknown artist"
