package com.tanos.inami.network

import com.tanos.inami.model.RemoteTrack

/** Songs a streaming service shows next to a video; the full build's YouTube provider supplies it. */
interface RelatedTracksSource {
    suspend fun related(seedUrl: String, limit: Int): List<RemoteTrack>
}
