package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult
import kotlinx.coroutines.flow.Flow

interface StreamingRepository {
    fun search(query: String, limit: Int = 30): Flow<InamiResult<List<RemoteTrack>>>

    suspend fun resolve(track: RemoteTrack): InamiResult<StreamResult>

    suspend fun resolveToSpec(track: RemoteTrack): InamiResult<MediaItemSpec>
}
