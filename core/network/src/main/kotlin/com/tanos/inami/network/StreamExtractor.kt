package com.tanos.inami.network

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult

interface StreamExtractor {
    val backend: com.tanos.inami.model.StreamSource

    suspend fun search(query: String, limit: Int = 30): List<RemoteTrack>

    suspend fun resolve(track: RemoteTrack): StreamResult

    suspend fun resolve(track: RemoteTrack, preferredItag: Int?): StreamResult = resolve(track)

    /** What people search for that starts like [query], most searched first; empty where the service has none. */
    suspend fun suggestions(query: String): List<String> = emptyList()
}
