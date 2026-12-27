package com.tanos.inami.model

/** A service whose account playlists sync with playlists on this phone. Ids of playlists and songs tell which one. */
enum class OnlineService(val label: String) {
    YOUTUBE_MUSIC("YouTube Music"),
    SPOTIFY("Spotify"),
    ;

    companion object {
        fun ofPlaylist(remotePlaylistId: String): OnlineService =
            if (remotePlaylistId.startsWith("spotify:")) SPOTIFY else YOUTUBE_MUSIC
    }
}

val YouTubeMusicPlaylist.service: OnlineService get() = OnlineService.ofPlaylist(id)

/** The id of the account's liked songs, the same for every account. */
val OnlineService.likedSongsId: String
    get() = when (this) {
        OnlineService.YOUTUBE_MUSIC -> "LM"
        OnlineService.SPOTIFY -> SpotifyIds.LIKED_SONGS
    }

/** The Songs tab of a YouTube Music library, which the service itself doesn't count as a playlist. */
const val YOUTUBE_LIBRARY_SONGS_ID = "LIBRARY_SONGS"

val YouTubeMusicPlaylist.isLibrarySongs: Boolean get() = id == YOUTUBE_LIBRARY_SONGS_ID

object SpotifyIds {
    const val LIKED_SONGS = "spotify:collection:tracks"
    private const val TRACK_URI = "spotify:track:"
    private const val TRACK_PAGE = "https://open.spotify.com/track/"

    fun trackUri(id: String): String = TRACK_URI + id

    fun trackPage(uri: String): String = TRACK_PAGE + uri.removePrefix(TRACK_URI)

    /** The song's `spotify:track:` address in a page link or address; null when it names no Spotify song. */
    fun trackUriIn(value: String?): String? = when {
        value == null -> null
        value.startsWith(TRACK_URI) -> value
        value.startsWith(TRACK_PAGE) -> trackUri(value.removePrefix(TRACK_PAGE).substringBefore('?'))
        else -> null
    }
}

/** A public Spotify playlist or album, both of which are imported as a playlist. */
data class SpotifyCollection(val id: String, val isAlbum: Boolean) {
    /** What the library keeps for it: the plain id of a playlist, `album:` and the id for an album. */
    val key: String get() = if (isAlbum) ALBUM_KEY + id else id
    val kind: String get() = if (isAlbum) "album" else "playlist"
    val url: String get() = "https://open.spotify.com/$kind/$id"

    companion object {
        private const val ALBUM_KEY = "album:"
        private val ID = Regex("[A-Za-z0-9]{22}")
        private val LINK = Regex(
            "(?:https?://open\\.spotify\\.com/(?:intl-[a-z-]{2,}/)?(?:user/[^/?#]+/|embed/)?(playlist|album)/|spotify:(playlist|album):)" +
                "([A-Za-z0-9]{22})(?![A-Za-z0-9])",
            RegexOption.IGNORE_CASE,
        )

        fun ofKey(key: String): SpotifyCollection? = key.removePrefix(ALBUM_KEY)
            .takeIf(ID::matches)
            ?.let { SpotifyCollection(it, isAlbum = key.startsWith(ALBUM_KEY)) }

        fun inLink(text: String): SpotifyCollection? = LINK.find(text)?.let { match ->
            val kind = match.groupValues[1].ifEmpty { match.groupValues[2] }
            SpotifyCollection(match.groupValues[3], isAlbum = kind.equals("album", ignoreCase = true))
        }
    }
}

/** Spotify itself can't play or download here; such a song goes through the same recording on YouTube Music. */
val RemoteTrack.spotifyUri: String? get() = SpotifyIds.trackUriIn(sourceUrl) ?: SpotifyIds.trackUriIn(sourceId)

val RemoteTrack.service: OnlineService get() = if (spotifyUri != null) OnlineService.SPOTIFY else OnlineService.YOUTUBE_MUSIC
