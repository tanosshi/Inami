package com.tanos.inami.network

import com.tanos.inami.model.RemoteArtist

interface ArtistSearchService {
    suspend fun search(query: String, limit: Int = 3): List<RemoteArtist>
}
