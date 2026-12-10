package com.tanos.inami.network

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamResult

interface StreamExtractor {
    val backend: com.tanos.inami.model.StreamSource

    suspend fun search(query: String, limit: Int = 30): List<RemoteTrack>

    suspend fun resolve(track: RemoteTrack): StreamResult

    suspend fun resolve(track: RemoteTrack, preferredItag: Int?): StreamResult = resolve(track)

    /** The extractor's own slower path, raced separately when its primary call can hang. */
    suspend fun resolveFallback(track: RemoteTrack): StreamResult = resolve(track)

    suspend fun searchSongs(query: String, limit: Int): List<RemoteTrack> = emptyList()

    suspend fun suggestions(query: String): List<String> = emptyList()
}
