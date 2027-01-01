package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.lengthFits
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** No online source answered, so whether the song exists online isn't known. */
class NoSourceAnsweredException(title: String) :
    UserFacingException("Couldn't search for “$title”: your online sources didn't answer.")

/**
 * The online upload of one known recording. YouTube Music's own song wins outright. Any other upload can be a slowed or
 * sped-up copy under the plain name, so it has to match the song's length: [durationMs], or what [catalogLengthMs] finds.
 * The wider search starts while a slow song search still runs. Null when the sources have no such song.
 */
suspend fun StreamingRepository.findRecording(
    title: String,
    artist: String?,
    durationMs: Long,
    queries: List<String>,
    limit: Int = 12,
    catalogLengthMs: suspend () -> Long = { 0L },
): RemoteTrack? {
    val songQuery = queries.firstOrNull() ?: return null
    val act = artist.orEmpty()
    val answered = AtomicBoolean(false)
    val found = coroutineScope {
        val songSearch = async {
            withTimeoutOrNull(SONG_SEARCH_WAIT_MS) { wantedSongs(songQuery) }
                ?.onSuccess { answered.set(true) }
                ?.getOrNull().orEmpty()
                .mapNotNull { hit -> LibraryUploadPicker.rank(title, act, hit, durationMs)?.let { hit to it } }
                .maxByOrNull { it.second }
        }
        val length = async(start = CoroutineStart.LAZY) { if (durationMs > 0L) durationMs else catalogLengthMs() }
        val uploadSearch = async {
            val early = withTimeoutOrNull(SONG_HEAD_START_MS) { songSearch.await() }
            if (early != null && LibraryUploadPicker.isFinal(early.second)) return@async null
            length.start()
            queries.firstNotNullOfOrNull { query ->
                libraryUpload(title, act, query, limit, length, onAnswer = { answered.set(true) })
            }
        }
        val song = songSearch.await()
        val pick = if (song != null && LibraryUploadPicker.isFinal(song.second)) {
            uploadSearch.cancel()
            song.first
        } else {
            val upload = uploadSearch.await()
            // The song search can also return plain uploads, which need the length check like any other.
            val checked = song?.takeIf { LibraryUploadPicker.isYouTubeMusicSong(it.second) || it.first.lengthFits(length.await()) }
            // A guest named on the official song makes it less certain, but still surer than a stranger's upload.
            val songIsSurer = checked != null && checked.second.exact && upload != null &&
                LibraryUploadPicker.rank(title, act, upload, durationMs)?.official != true
            if (songIsSurer) checked.first else upload ?: checked?.first
        }
        length.cancel()
        pick
    }
    if (found == null && !answered.get()) throw NoSourceAnsweredException(title)
    return found
}

/**
 * The best upload under the song's name when none has its length [releasedMs]: a longer cut, or a copy nobody labelled as
 * altered. Whoever plays it has to say that the length differs. Labelled versions and short clips stay out.
 */
suspend fun StreamingRepository.uploadOfOtherLength(
    title: String,
    artist: String?,
    releasedMs: Long,
    queries: List<String>,
    limit: Int = 12,
): RemoteTrack? {
    val anyLength = CompletableDeferred(0L)
    return queries.firstNotNullOfOrNull { query ->
        libraryUpload(title, artist.orEmpty(), query, limit, anyLength, onAnswer = {}) { it.durationMs in releasedMs / 2..releasedMs * 2 }
    }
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
    var best: Pair<RemoteTrack, LibraryUploadPicker.Rank>? = null
    val deadline = nowMs() + waitMs
    try {
        while (best?.second?.let(LibraryUploadPicker::isFinal) != true) {
            val left = deadline - nowMs()
            val wait = when (best?.first?.backend) {
                null -> left
                // SoundCloud answers first, mostly with fan uploads; the official one deserves a moment longer.
                StreamSource.SOUNDCLOUD -> minOf(maxOf(graceMs, SOUNDCLOUD_GRACE_MS), left)
                else -> minOf(graceMs, left)
            }
            if (wait <= 0L) break
            val batch = withTimeoutOrNull(wait) { batches.receiveCatching() }?.getOrNull() ?: break
            for (hit in batch) {
                val rank = LibraryUploadPicker.rank(title, artist.orEmpty(), hit)?.takeIf { it.score >= minimum } ?: continue
                if (best == null || rank > best.second) best = hit to rank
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

private fun nowMs(): Long = System.nanoTime() / 1_000_000L

private const val QUICK_MATCH_GRACE_MS = 400L
private const val SOUNDCLOUD_GRACE_MS = 2_000L
private const val SONG_SEARCH_WAIT_MS = 4_000L

/** Most song searches answer around this; only slower ones cost the extra requests. */
private const val SONG_HEAD_START_MS = 900L
