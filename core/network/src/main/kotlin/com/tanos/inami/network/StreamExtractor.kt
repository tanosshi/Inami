package com.tanos.inami.network

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult

interface StreamExtractor {
    val backend: com.tanos.inami.model.StreamSource

    suspend fun search(query: String, limit: Int = 30): List<RemoteTrack>

    suspend fun resolve(track: RemoteTrack): StreamResult

    suspend fun resolve(track: RemoteTrack, preferredItag: Int?): StreamResult = resolve(track)

    /** Song results only, with the performing artist rather than the uploading channel; empty where the service has none. */
    suspend fun searchSongs(query: String, limit: Int): List<RemoteTrack> = emptyList()

    /** What people search for that starts like [query], most searched first; empty where the service has none. */
    suspend fun suggestions(query: String): List<String> = emptyList()
}
