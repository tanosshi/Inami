package com.tanos.inami.provider.spotify.data

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyIds
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException

internal fun JsonObject.child(vararg path: String): JsonObject? =
    path.fold(this as JsonObject?) { node, key -> node?.get(key) as? JsonObject }

internal fun JsonObject.list(key: String): List<JsonElement> = (get(key) as? JsonArray).orEmpty()
internal fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
internal fun JsonObject.number(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull
internal fun JsonObject.flag(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull

/** One request's part of a list. [listed] counts every entry, also those Inami can't use. */
internal class SpotifyPage<T>(val items: List<T>, val listed: Int, val total: Int)

/** A song at one place of a playlist. [uid] names the place, so a song that is in there twice has two. */
internal data class SpotifyEntry(val uid: String, val track: RemoteTrack)

/** [revision] changes with every edit of the playlist; Liked Songs has none. */
internal class SpotifyLibraryEntry(val playlist: YouTubeMusicPlaylist, val revision: String?)

internal object SpotifyParser {
    fun username(data: JsonObject): String = data.child("me", "profile")?.text("username")
        ?: throw IOException("Spotify didn't name the account")

    fun playlists(data: JsonObject, username: String): SpotifyPage<SpotifyLibraryEntry> {
        val library = data.child("me", "libraryV3") ?: throw IOException("Spotify answered without the account's playlists")
        val listed = library.list("items")
        return SpotifyPage(
            items = listed.mapNotNull { entry ->
                val item = (entry as? JsonObject)?.child("item", "data") ?: return@mapNotNull null
                libraryEntry(item, username)?.let { SpotifyLibraryEntry(it, item.text("revisionId")) }
            },
            listed = listed.size,
            total = library.total() ?: listed.size,
        )
    }

    private fun libraryEntry(data: JsonObject, username: String): YouTubeMusicPlaylist? {
        val uri = data.text("uri") ?: return null
        return when (data.text("__typename")) {
            "PseudoPlaylist" -> if (uri != SpotifyIds.LIKED_SONGS) null else YouTubeMusicPlaylist(
                id = uri,
                title = data.text("name") ?: "Liked Songs",
                trackCount = data.number("count")?.toInt(),
                thumbnailUrl = data.child("image")?.cover(),
                isLikedSongs = true,
                canEdit = false,
                isOwn = false,
            )
            "Playlist" -> data.named(uri)?.copy(isOwn = data.child("ownerV2", "data")?.text("username") == username)
            else -> null
        }
    }

    fun playlist(data: JsonObject, uri: String): YouTubeMusicPlaylist? {
        val playlist = data.child("playlistV2") ?: return null
        return playlist.named(uri)?.copy(isOwn = playlist.child("currentUserCapabilities")?.flag("canEditMetadata") == true)
    }

    private fun JsonObject.named(uri: String): YouTubeMusicPlaylist? {
        val can = child("currentUserCapabilities")
        if (can?.flag("canView") == false) return null
        return YouTubeMusicPlaylist(
            id = uri,
            title = text("name") ?: return null,
            thumbnailUrl = child("images")?.list("items")?.firstNotNullOfOrNull { (it as? JsonObject)?.cover() },
            canEdit = can?.flag("canEditItems") == true,
        )
    }

    fun likedSongs(data: JsonObject): SpotifyPage<RemoteTrack> {
        val tracks = data.child("me", "library", "tracks") ?: throw IOException("Spotify answered without the liked songs")
        val listed = tracks.list("items")
        return SpotifyPage(
            items = listed.mapNotNull { entry ->
                val track = (entry as? JsonObject)?.child("track") ?: return@mapNotNull null
                track.child("data")?.let { track(it, uri = track.text("_uri") ?: it.text("uri"), lengthKey = "duration") }
            },
            listed = listed.size,
            total = tracks.total() ?: throw IOException("Spotify didn't count the liked songs"),
        )
    }

    fun playlistSongs(data: JsonObject): SpotifyPage<SpotifyEntry> {
        val content = data.child("playlistV2", "content") ?: throw IOException("Spotify answered without the playlist's songs")
        val listed = content.list("items")
        return SpotifyPage(
            items = listed.mapNotNull { entry ->
                val uid = (entry as? JsonObject)?.text("uid") ?: return@mapNotNull null
                val track = entry.child("itemV2", "data")?.let { track(it, uri = it.text("uri"), lengthKey = "trackDuration") }
                track?.let { SpotifyEntry(uid, it) }
            },
            listed = listed.size,
            total = content.total() ?: throw IOException("Spotify didn't count the playlist's songs"),
        )
    }

    fun songCount(data: JsonObject): Int =
        data.child("playlistV2", "content")?.total() ?: throw IOException("Spotify didn't count the playlist's songs")

    fun searchResults(data: JsonObject): List<RemoteTrack> {
        val tracks = data.child("searchV2", "tracksV2") ?: throw IOException("Spotify search answered without songs")
        return tracks.list("items").mapNotNull { entry ->
            val track = (entry as? JsonObject)?.child("item", "data") ?: return@mapNotNull null
            if (track.child("playability")?.flag("playable") == false) return@mapNotNull null
            track(track, uri = track.text("uri"), lengthKey = "duration")
        }
    }

    /** Null for podcast episodes, songs from the user's own computer and songs Spotify took down. */
    private fun track(data: JsonObject, uri: String?, lengthKey: String): RemoteTrack? {
        val address = SpotifyIds.trackUriIn(uri) ?: return null
        val album = data.child("albumOfTrack")
        return RemoteTrack(
            sourceId = address,
            sourceUrl = SpotifyIds.trackPage(address),
            title = data.text("name") ?: return null,
            artist = data.child("artists")?.list("items").orEmpty()
                .mapNotNull { (it as? JsonObject)?.child("profile")?.text("name") }
                .joinToString(", ").ifBlank { null },
            album = album?.text("name"),
            durationMs = data.child(lengthKey)?.number("totalMilliseconds") ?: 0L,
            thumbnailUrl = album?.child("coverArt")?.cover(),
            backend = StreamSource.NEWPIPE,
            namedByCatalog = true,
        )
    }

    private fun JsonObject.total(): Int? = number("totalCount")?.toInt()

    /** The largest picture; playlist covers with no size given come first in the list. */
    private fun JsonObject.cover(): String? = list("sources").mapNotNull { it as? JsonObject }
        .maxByOrNull { it.number("width") ?: 0L }
        ?.text("url")
        ?.replace(SMALL_COVER, LARGE_COVER)

    private const val SMALL_COVER = "ab67616d00001e02"
    private const val LARGE_COVER = "ab67616d0000b273"
}
