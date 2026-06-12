package com.tanos.inami.data

import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import kotlinx.coroutines.flow.Flow

interface MetadataRepository {
    suspend fun enrich(songId: Long, input: MetadataInput): Pair<MetadataResult, List<MetadataDiff>>

    fun observe(songId: Long): Flow<MetadataResult?>

    suspend fun isEnriched(songId: Long): Boolean

    suspend fun cachedArtworkUri(artworkUrl: String): String?
}
