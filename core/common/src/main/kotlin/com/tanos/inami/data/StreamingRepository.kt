package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.OnlineRowPurpose
import com.tanos.inami.common.collapseTrackVersions
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import kotlinx.coroutines.flow.Flow

/** A song search that did not run or did not finish; [retryAtMillis] is when the provider takes searches again. */
class SongSearchUnavailableException(
    val retryAtMillis: Long?,
    cause: Throwable? = null,
) : java.io.IOException("Song search unavailable", cause)

interface StreamingRepository {
    /** False in builds without online music: songs that aren't in the library can't play at all. */
    val isAvailable: Boolean get() = true

    fun search(query: String, limit: Int = 30): Flow<InamiResult<List<RemoteTrack>>>

    fun invalidateSearch(query: String) = Unit

    /** Completions for a half-typed search; empty when online search is off or nothing comes back. */
    suspend fun searchSuggestions(query: String): List<String> = emptyList()

    /**
     * YouTube Music song results for [query]. Plain YouTube search names the uploading channel as the artist, so
     * releases on shared distributor channels ("Release - Topic") never match their real artist there.
     */
    suspend fun searchSongs(query: String, limit: Int = 10): List<RemoteTrack> = emptyList()

    /** [searchSongs] that reports a search that could not run instead of returning no results. */
    suspend fun searchSongsResult(query: String, limit: Int = 10): Result<List<RemoteTrack>> =
        Result.success(searchSongs(query, limit))

    /**
     * Plain YouTube uploads for [query], cleaned the way the search screen shows them ("Artist - Title (Lyrics)"
     * becomes artist and title). Finds songs that only exist as fan uploads, never in the YouTube Music catalog.
     */
    suspend fun searchVideosResult(query: String, limit: Int = 10): Result<List<RemoteTrack>> =
        Result.success(emptyList())

    /**
     * [search] for one song the user already chose. Nothing they hide from search and suggestions is left out, and it
     * ends as soon as every source answered, without waiting for covers.
     */
    fun wantedUploads(query: String, limit: Int = 30): Flow<InamiResult<List<RemoteTrack>>> = search(query, limit)

    /** [searchSongsResult] for one song the user already chose, explicit songs included. */
    suspend fun wantedSongs(query: String, limit: Int = 10): Result<List<RemoteTrack>> = searchSongsResult(query, limit)

    /** [searchVideosResult] for one song the user already chose, explicit songs included. */
    suspend fun wantedVideos(query: String, limit: Int = 10): Result<List<RemoteTrack>> = searchVideosResult(query, limit)

    fun searchArtists(query: String, limit: Int = 3): Flow<InamiResult<List<RemoteArtist>>>

    suspend fun canonicalizeArtistName(name: String): String?

    suspend fun cleanTrackMetadata(track: RemoteTrack): RemoteTrack

    /** [track] with its matched album cover, as search shows it; unchanged when covers are off, offline or unmatched. */
    suspend fun withAlbumCover(track: RemoteTrack): RemoteTrack = track

    fun normalizeTrackMetadata(track: RemoteTrack): RemoteTrack = track

    /**
     * Online [rows] from outside the search screen (radio, feeds, playlists) cleaned the way search cleans its own,
     * order kept. Synchronous and network-free; run it off the main thread for long lists.
     */
    fun cleanOnlineRows(rows: List<RemoteTrack>, purpose: OnlineRowPurpose): List<RemoteTrack> {
        val named = rows.map(::normalizeTrackMetadata)
        return if (purpose == OnlineRowPurpose.DISCOVERY) collapseTrackVersions(named) else named
    }

    suspend fun albumTracks(artist: String, album: String): List<CatalogTrack>

    suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult>

    /**
     * The best audio of exactly this YouTube upload, never a small format or a stand-in from elsewhere. [refused] is
     * an earlier answer YouTube turned away, so its source is left out.
     */
    suspend fun resolveForDownload(track: RemoteTrack, refused: StreamResult? = null): InamiResult<StreamResult> =
        InamiResult.Error(UnsupportedOperationException("No streams to download here"))

    suspend fun resolveToSpec(
        track: RemoteTrack,
        forceRefresh: Boolean = false,
    ): InamiResult<MediaItemSpec>

    /**
     * The song to play or download for [track]: itself, or for a Spotify song the same recording on YouTube Music.
     * Null when there is none; a failure means it could not be looked up now.
     */
    suspend fun playableTrack(track: RemoteTrack): Result<RemoteTrack?> = Result.success(track)

    suspend fun prefetchToSpec(track: RemoteTrack): InamiResult<MediaItemSpec>

    suspend fun resolveToSpecForLater(track: RemoteTrack): InamiResult<MediaItemSpec> = resolveToSpec(track)

    suspend fun preresolveToSpec(track: RemoteTrack): InamiResult<MediaItemSpec> = prefetchToSpec(track)

    fun keepPeerStreams(currentSourceUrl: String?, nextSourceUrl: String?) = Unit

    fun peerStreamFailed(sourceUrl: String) = Unit
}
