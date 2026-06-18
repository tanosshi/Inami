package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteArtist
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import kotlinx.coroutines.flow.Flow

interface StreamingRepository {
    fun search(query: String, limit: Int = 30): Flow<InamiResult<List<RemoteTrack>>>

    fun searchArtists(query: String, limit: Int = 3): Flow<InamiResult<List<RemoteArtist>>>

    suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult>

    suspend fun resolveToSpec(track: RemoteTrack): InamiResult<MediaItemSpec>
}
