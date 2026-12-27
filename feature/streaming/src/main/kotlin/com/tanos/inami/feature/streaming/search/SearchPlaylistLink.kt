package com.tanos.inami.feature.streaming.search

import com.tanos.inami.model.SpotifyCollection
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class SearchPlaylistLink(
    val source: PlaylistLinkSource,
    val playlistId: String,
    val url: String,
    val title: String,
    val trackCount: Int? = null,
    val thumbnailUrl: String? = null,
    val owner: String? = null,
    val description: String? = null,
)

/** What the link opens, as a section label. */
internal val SearchPlaylistLink.label: String
    get() = when (source) {
        PlaylistLinkSource.YOUTUBE_MUSIC -> "YouTube Music playlist"
        PlaylistLinkSource.SPOTIFY -> "Spotify ${SpotifyCollection.ofKey(playlistId)?.kind ?: "playlist"}"
    }

enum class PlaylistLinkSource {
    YOUTUBE_MUSIC,
    SPOTIFY,
}

internal fun searchPlaylistLinkOf(input: String): SearchPlaylistLink? {
    val trimmed = input.trim()
    SpotifyCollection.inLink(trimmed)?.let { collection ->
        return SearchPlaylistLink(
            source = PlaylistLinkSource.SPOTIFY,
            playlistId = collection.key,
            url = collection.url,
            title = "Spotify ${collection.kind}",
        )
    }
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (host !in YOUTUBE_PLAYLIST_HOSTS || uri.path?.trimEnd('/') !in YOUTUBE_PLAYLIST_PATHS) return null
    val playlistId = uri.rawQuery.orEmpty()
        .split('&')
        .firstOrNull { it.substringBefore('=') == "list" }
        ?.substringAfter('=', "")
        ?.let { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }
        ?.removePrefix("VL")
        ?.takeIf { YOUTUBE_PLAYLIST_ID.matches(it) }
        ?: return null
    return SearchPlaylistLink(
        source = PlaylistLinkSource.YOUTUBE_MUSIC,
        playlistId = playlistId,
        url = "https://music.youtube.com/playlist?list=$playlistId",
        title = "YouTube Music playlist",
    )
}

private val YOUTUBE_PLAYLIST_HOSTS = setOf(
    "music.youtube.com",
    "youtube.com",
    "www.youtube.com",
    "m.youtube.com",
)
private val YOUTUBE_PLAYLIST_PATHS = setOf("/playlist", "/watch")
private val YOUTUBE_PLAYLIST_ID = Regex("[A-Za-z0-9_-]{10,}")
