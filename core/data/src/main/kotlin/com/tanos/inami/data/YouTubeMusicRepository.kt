package com.tanos.inami.data

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.ArtistDiscography
import com.tanos.inami.model.ArtistRelease
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.RecommendationFailure
import com.tanos.inami.model.RecommendationProviderResult
import com.tanos.inami.model.YOUTUBE_LIBRARY_SONGS_ID
import com.tanos.inami.model.YouTubeMusicLibrary
import com.tanos.inami.model.YouTubeMusicPlaylist
import kotlinx.coroutines.flow.StateFlow

interface PlaylistAccount {
    val connection: StateFlow<YouTubeMusicConnection>

    /** Signs in with the cookies of a browser session and loads the account's playlists. */
    suspend fun connect(cookieText: String): Result<YouTubeMusicLibrary>
    suspend fun refreshLibrary(): Result<YouTubeMusicLibrary>
    suspend fun playlistTracks(playlistId: String, preferCache: Boolean = true): Result<List<RemoteTrack>>

    /** The playlist as it is online right now; unlike [playlistTracks] it fails rather than fall back to an old copy. */
    suspend fun currentPlaylistTracks(playlistId: String): Result<List<RemoteTrack>> =
        playlistTracks(playlistId, preferCache = false)
    suspend fun playlistMetadata(playlistId: String): Result<YouTubeMusicPlaylist>
    suspend fun addToPlaylist(remotePlaylistId: String, trackIds: List<String>): Result<Map<String, String>>

    /** Takes the songs out of an online playlist this account can edit. Songs it no longer has count as removed. */
    suspend fun removeFromPlaylist(remotePlaylistId: String, trackIds: Set<String>): Result<Unit>

    /** Makes a new private playlist in the account and lists it in [connection] at once. */
    suspend fun createPlaylist(title: String): Result<YouTubeMusicPlaylist> =
        Result.failure(UnsupportedOperationException("Creating online playlists is unavailable."))
    suspend fun renamePlaylist(remotePlaylistId: String, title: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Renaming online playlists is unavailable."))

    /** Puts the songs of an online playlist in the order of [trackIds]. Songs that aren't in it stay where they are. */
    suspend fun reorderPlaylist(remotePlaylistId: String, trackIds: List<String>): Result<Unit> =
        Result.failure(UnsupportedOperationException("Reordering online playlists is unavailable."))

    /** Takes the playlist out of the account, which deletes it when the account made it. */
    suspend fun deletePlaylist(remotePlaylistId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Deleting online playlists is unavailable."))
    suspend fun exportSession(): String? = null
    suspend fun disconnect()
}

interface SpotifyRepository : PlaylistAccount {
    /** The same recording on Spotify, or null when it has none. */
    suspend fun findRecording(title: String, artist: String, durationMs: Long): Result<RemoteTrack?>
}

interface YouTubeMusicRepository : PlaylistAccount {
    suspend fun warmPlaylistTracksCache()

    suspend fun listeningHistory(preferCache: Boolean = true): Result<List<RemoteTrack>> = Result.success(emptyList())

    suspend fun onStreamingEngineState(enabled: Boolean)
    suspend fun searchTrack(query: String): Result<RemoteTrack?> = searchTracks(query).map { it.firstOrNull() }

    /**
     * What a search lists, best first: catalogue songs, or with [videos] the uploads that never became one.
     * Needs a linked account but asks signed out, so lookups stay out of its search history.
     */
    suspend fun searchTracks(query: String, videos: Boolean = false): Result<List<RemoteTrack>>

    suspend fun trackArtist(videoId: String): String? = null

    suspend fun trackInfo(videoId: String): RemoteTrack? = null
    suspend fun startRadio(
        seedVideoId: String,
        limit: Int = 25,
        fresh: Boolean = false,
    ): RecommendationProviderResult =
        RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE)
    suspend fun continueRadio(
        continuation: String,
        mode: com.tanos.inami.model.YouTubeRecommendationMode,
        limit: Int = 25,
    ): RecommendationProviderResult =
        RecommendationProviderResult.Failure(RecommendationFailure.UNAVAILABLE)
    /** Asks signed out: it runs while the person is still typing. */
    suspend fun searchPlaylists(query: String, limit: Int = 8): Result<List<YouTubeMusicPlaylist>> =
        Result.success(emptyList())

    /** Searches as the linked account, which puts [query] in its search history. Only for a search the person submitted. */
    suspend fun recordSearch(query: String) = Unit

    /** YouTube Music's song search as anyone sees it, with the explicit mark other searches lack. Needs no account. */
    suspend fun catalogSongs(query: String): Result<List<RemoteTrack>> = Result.success(emptyList())

    /** Every album, EP and single of [artistName]; null when the catalog has no such artist. Needs no account. */
    suspend fun artistDiscography(artistName: String): Result<ArtistDiscography?> = Result.success(null)

    /** The official song read from its album's page, for songs the song search leaves out. Null when it isn't there. */
    suspend fun songOnAlbum(title: String, artist: String, album: String, durationMs: Long): Result<RemoteTrack?> =
        Result.success(null)

    suspend fun releaseTracks(release: ArtistRelease): Result<List<RemoteTrack>> = Result.success(emptyList())

    /** The catalog's own song list of an artist, features on other artists' releases included. */
    suspend fun artistSongs(discography: ArtistDiscography): Result<List<RemoteTrack>> = Result.success(emptyList())
    suspend fun diagnosticReport(): String
}

/**
 * The same recording on YouTube Music, or null when it has none. Looks at every result, since the first one is often
 * another song of the artist, and at videos last, since some songs exist only as one.
 */
suspend fun YouTubeMusicRepository.findRecording(title: String, artist: String, durationMs: Long): Result<RemoteTrack?> {
    val query = listOf(artist, title).filter(String::isNotBlank).joinToString(" ")
    for (videos in listOf(false, true)) {
        val results = searchTracks(query, videos).getOrElse { return Result.failure(it) }
        TrackMatching.best(
            targetTitle = title,
            targetArtist = artist,
            targetDurationMs = durationMs,
            candidates = if (videos) results.filterNot { TrackMatching.isOtherVersion(title, it.title) } else results,
            title = RemoteTrack::title,
            artist = RemoteTrack::artist,
            durationMs = RemoteTrack::durationMs,
            minimum = TrackMatching.SameRecording,
        )?.let { return Result.success(it) }
    }
    return Result.success(null)
}

/** Playlists of other people, mixes, albums and Liked songs take no edits. */
fun YouTubeMusicLibrary.canOnlyFollow(remotePlaylistId: String): Boolean {
    val id = remotePlaylistId.removePrefix("VL")
    val own = playlists.firstOrNull { it.id.removePrefix("VL") == id } ?: return true
    return !own.canEdit || own.isLikedSongs || id == "LM" || id == YOUTUBE_LIBRARY_SONGS_ID || id.startsWith("RD") || id.startsWith("OLAK")
}
