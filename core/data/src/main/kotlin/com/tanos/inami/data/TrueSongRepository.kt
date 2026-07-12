package com.tanos.inami.data

import com.tanos.inami.model.Song

enum class TrueSongVerdict {
    TRUE,
    FALSE,
    UNAVAILABLE,
}

data class TrueSongCheck(
    val verdict: TrueSongVerdict,
    val localDurationMs: Long,
    val referenceDurationsMs: Map<String, Long>,
)

interface TrueSongRepository {
    suspend fun check(song: Song): TrueSongCheck

    suspend fun resolve(song: Song, onProgress: (String) -> Unit = {}): Long
}
