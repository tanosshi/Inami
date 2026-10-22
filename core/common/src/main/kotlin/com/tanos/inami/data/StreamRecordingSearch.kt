package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.RemoteTrack
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The online upload of one known recording. Search emits once per backend, so taking the first emission
 * let SoundCloud's quick fan uploads win before YouTube answered; this waits for every backend (bounded)
 * unless a near-perfect match turns up first.
 */
suspend fun StreamingRepository.findRecording(
    title: String,
    artist: String?,
    durationMs: Long,
    queries: List<String>,
    limit: Int = 12,
): RemoteTrack? {
    for (query in queries) {
        var best: Pair<RemoteTrack, Float>? = null
        withTimeoutOrNull(RECORDING_SEARCH_WAIT_MS) {
            search(query, limit).takeWhile { result ->
                (result as? InamiResult.Success)?.data?.forEach { hit ->
                    val score = TrackMatching.score(title, artist, durationMs, hit.title, hit.artist, hit.durationMs)
                    if (score != null && score >= TrackMatching.DefaultMinimum && score > (best?.second ?: 0f)) {
                        best = hit to score
                    }
                }
                (best?.second ?: 0f) < STRONG_MATCH
            }.collect {}
        }
        best?.let { return it.first }
    }
    return null
}

/** Every backend's results for [query] once all have answered, or what arrived within [waitMs]. */
suspend fun StreamingRepository.settledSearch(
    query: String,
    limit: Int,
    waitMs: Long = RECORDING_SEARCH_WAIT_MS,
): List<RemoteTrack> {
    var latest = emptyList<RemoteTrack>()
    withTimeoutOrNull(waitMs) {
        search(query, limit).collect { result -> (result as? InamiResult.Success)?.let { latest = it.data } }
    }
    return latest
}

private const val RECORDING_SEARCH_WAIT_MS = 5_000L
private const val STRONG_MATCH = 0.95f
