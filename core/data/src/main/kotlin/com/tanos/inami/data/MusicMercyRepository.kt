package com.tanos.inami.data

interface MusicMercyRepository {
    suspend fun dailySelection(username: String, nowEpochSec: Long = System.currentTimeMillis() / 1_000L): MusicMercySelection
    suspend fun gamble(username: String, nowEpochSec: Long = System.currentTimeMillis() / 1_000L): MusicMercySelection
    suspend fun dismiss(username: String, trackKey: String, untilEpochSec: Long)
    suspend fun block(username: String, trackKey: String)
    suspend fun rebuild(username: String)

    suspend fun libraryRevivals(nowEpochSec: Long = System.currentTimeMillis() / 1_000L): List<Long>
}

data class MusicMercySelection(
    val username: String,
    val aggregateVersion: Int,
    val candidateCount: Int,
    val seed: Long,
    val calculationTimeMs: Long,
    val results: List<MusicMercyResult>,
    val filteringReasons: Map<String, Int>,
)

data class MusicMercyResult(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String?,
    val confidence: Double,
    val lastPlayedEpochSec: Long,
    val totalScrobbles: Long,
    val historicalStrength: Double,
    val regularity: Double,
    val dormancy: Double,
    val listeningDrop: Double,
    val lovedSignal: Double,
    val penalties: Double,
    val localSongId: Long?,
    val localUnavailable: Boolean,
)
