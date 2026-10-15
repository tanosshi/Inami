package com.tanos.inami.data

import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

interface StreamedPlaysRepository {
    fun observeTopStreamed(limit: Int): Flow<List<StreamedPlay>>

    suspend fun record(song: Song, playedAtSec: Long)
}

@Serializable
data class StreamedPlay(
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val sourceUrl: String,
    val backend: String? = null,
    val durationMs: Long = 0L,
    val playCount: Int = 0,
    val lastPlayedSec: Long = 0L,
)
