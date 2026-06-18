package com.tanos.inami.data

import com.tanos.inami.data.metadata.MetadataDiff
import com.tanos.inami.data.metadata.MetadataInput
import com.tanos.inami.data.metadata.MetadataResult
import com.tanos.inami.data.metadata.SongComment
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

sealed interface EnrichmentStatus {
    data object Idle : EnrichmentStatus
    data class Processing(
        val song: Song,
        val step: String,
    ) : EnrichmentStatus
}

interface MetadataRepository {
    suspend fun enrich(songId: Long, input: MetadataInput): Pair<MetadataResult, List<MetadataDiff>>

    fun observe(songId: Long): Flow<MetadataResult?>

    suspend fun isEnriched(songId: Long): Boolean

    suspend fun cachedArtworkUri(artworkUrl: String): String?

    suspend fun fetchComments(artist: String, title: String): List<SongComment>

    suspend fun fetchArtistComments(name: String): List<SongComment>

    fun triggerEnrichment()

    fun observeCountNeedingEnrichment(): Flow<Int>

    fun observeSongsNeedingEnrichment(): Flow<List<Song>>

    fun observeEnrichedSongs(): Flow<List<Song>>

    fun observeEnrichmentStatus(): Flow<EnrichmentStatus>

    fun skipCurrent()

    fun stopEnrichment()

    fun restartEnrichment()

    suspend fun exportCachedSyncedLyrics(): LyricsExportSummary
}

data class LyricsExportSummary(
    val syncedFound: Int,
    val exported: Int,
    val skipped: Int,
    val failed: Int,
)
