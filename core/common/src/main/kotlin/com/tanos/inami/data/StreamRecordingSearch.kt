package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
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
                    if (!hit.isStreamable() || TrackMatching.isOtherVersion(title, hit.title)) return@forEach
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
    val songQuery = queries.firstOrNull() ?: return null
    return searchSongs(songQuery)
        .filter { hit -> hit.isStreamable() && !TrackMatching.isOtherVersion(title, hit.title) }
        .mapNotNull { hit ->
            TrackMatching.score(title, artist, durationMs, hit.title, hit.artist, hit.durationMs)
                ?.takeIf { it >= TrackMatching.DefaultMinimum }
                ?.let { hit to it }
        }
        .maxByOrNull { it.second }
        ?.first
}

/**
 * A good upload of one recording, fast: once a match turns up, other sources get [graceMs] to beat it. The search
 * flow stays open for cover lookups, so waiting for it to finish would cost the whole [waitMs] every time.
 */
suspend fun StreamingRepository.quickRecording(
    title: String,
    artist: String?,
    query: String,
    limit: Int,
    minimum: Float = TrackMatching.DefaultMinimum,
    graceMs: Long = QUICK_MATCH_GRACE_MS,
    waitMs: Long = RECORDING_SEARCH_WAIT_MS,
): RemoteTrack? = coroutineScope {
    val batches = Channel<List<RemoteTrack>>(Channel.CONFLATED)
    val searching = launch {
        search(query, limit).collect { result -> (result as? InamiResult.Success)?.let { batches.send(it.data) } }
        batches.close()
    }
    var best: Pair<RemoteTrack, Float>? = null
    val deadline = nowMs() + waitMs
    try {
        while ((best?.second ?: 0f) < STRONG_MATCH) {
            val left = deadline - nowMs()
            val wait = if (best == null) left else minOf(graceMs, left)
            if (wait <= 0L) break
            val batch = withTimeoutOrNull(wait) { batches.receiveCatching() }?.getOrNull() ?: break
            batch.forEach { hit ->
                if (!hit.isStreamable() || TrackMatching.isOtherVersion(title, hit.title)) return@forEach
                val score = TrackMatching.score(title, artist, 0L, hit.title, hit.artist, hit.durationMs)
                if (score != null && score >= minimum && score > (best?.second ?: 0f)) best = hit to score
            }
        }
    } finally {
        searching.cancel()
    }
    best?.first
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

/** Soulseek hits are download-only; a lone well-named file used to win and then fail to play. */
private fun RemoteTrack.isStreamable(): Boolean = backend != StreamSource.SOULSEEK
private fun nowMs(): Long = System.nanoTime() / 1_000_000L

private const val STRONG_MATCH = 0.95f
private const val QUICK_MATCH_GRACE_MS = 400L
