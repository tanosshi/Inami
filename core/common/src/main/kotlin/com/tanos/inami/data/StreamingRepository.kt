package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import kotlinx.coroutines.flow.Flow

interface StreamingRepository {
    fun search(query: String, limit: Int = 30): Flow<InamiResult<List<RemoteTrack>>>

    fun invalidateSearch(query: String) = Unit

    fun searchArtists(query: String, limit: Int = 3): Flow<InamiResult<List<RemoteArtist>>>

    suspend fun canonicalizeArtistName(name: String): String?

    suspend fun cleanTrackMetadata(track: RemoteTrack): RemoteTrack

    fun normalizeTrackMetadata(track: RemoteTrack): RemoteTrack = track

    suspend fun albumTracks(artist: String, album: String): List<CatalogTrack>

    suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult>

    suspend fun resolveToSpec(
        track: RemoteTrack,
        forceRefresh: Boolean = false,
    ): InamiResult<MediaItemSpec>

    /** Cheap background resolve: NewPipe only, never spawns a yt-dlp process. */
    suspend fun prefetchToSpec(track: RemoteTrack): InamiResult<MediaItemSpec>
}
