package com.tanos.inami.data.internal

import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Uploads from another service that are close enough to play in place of [wanted], best first. A stand-in must carry
 * every word of the wanted title, credit the wanted artist in its uploader or title, agree on duration when both are
 * known, and add no word that marks a different version (live, remix, cover, sped up...).
 */
internal fun rankStandIns(wanted: RemoteTrack, candidates: List<RemoteTrack>): List<RemoteTrack> {
    val titleWords = words(wanted.title) - NOISE_WORDS
    if (titleWords.isEmpty()) return emptyList()
    val artistWords = wanted.artist
        ?.takeUnless { it.isBlank() || it.equals("Unknown", ignoreCase = true) }
        ?.let { words(ArtistCredit.primary(it)) - NOISE_WORDS }
        .orEmpty()
    // Without an artist to confirm, only a matching length tells two same-titled songs apart.
    if (artistWords.isEmpty() && wanted.durationMs <= 0L) return emptyList()
    return candidates
        .filter { candidate ->
            val candidateTitle = words(candidate.title)
            val candidateWords = candidateTitle + words(candidate.artist.orEmpty())
            candidateWords.containsAll(titleWords) &&
                candidateWords.containsAll(artistWords) &&
                (candidateTitle - titleWords - artistWords).none { it in VERSION_WORDS } &&
                durationsAgree(wanted.durationMs, candidate.durationMs, required = artistWords.isEmpty())
        }
        .sortedWith(
            compareBy<RemoteTrack>(
                { durationGapMs(wanted.durationMs, it.durationMs) },
                { (words(it.title) - titleWords - artistWords - NOISE_WORDS).size },
            ),
        )
}

/** "Artist Title" for searching another service, or null when the track has no usable title. */
internal fun standInQuery(track: RemoteTrack): String? {
    val artist = track.artist
        ?.takeUnless { it.isBlank() || it.equals("Unknown", ignoreCase = true) }
        ?.let(ArtistCredit::primary)
    return listOfNotNull(artist, track.title.takeIf(String::isNotBlank))
        .joinToString(" ")
        .takeIf { track.title.isNotBlank() }
}

/**
 * Starts every stage at once and returns the first non-null result in list order, so an earlier stage wins whenever it
 * succeeds and a later one only stands in when everything before it came up empty. A failing stage counts as empty.
 */
internal suspend fun <T : Any> firstByPriority(
    stages: List<suspend () -> T?>,
    onFailure: (index: Int, error: Throwable) -> Unit = { _, _ -> },
): T? = coroutineScope {
    val running = stages.mapIndexed { index, stage ->
        async {
            try {
                stage()
            } catch (timeout: TimeoutCancellationException) {
                // A stage's own timeout must not cancel the others or the caller.
                onFailure(index, timeout)
                null
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                onFailure(index, error)
                null
            }
        }
    }
    for (stage in running) {
        val value = stage.await() ?: continue
        running.forEach { it.cancel() }
        return@coroutineScope value
    }
    null
}

private fun durationsAgree(wantedMs: Long, candidateMs: Long, required: Boolean): Boolean {
    if (wantedMs <= 0L || candidateMs <= 0L) return !required
    return abs(wantedMs - candidateMs) <= maxOf(DURATION_TOLERANCE_MS, wantedMs * DURATION_TOLERANCE_PERCENT / 100)
}

private fun durationGapMs(wantedMs: Long, candidateMs: Long): Long =
    if (wantedMs <= 0L || candidateMs <= 0L) Long.MAX_VALUE / 2 else abs(wantedMs - candidateMs)

private fun words(text: String): Set<String> =
    WORD.findAll(text.lowercase()).map { it.value }.toSet()

private val WORD = Regex("[\\p{L}\\p{N}]+")

/** Words uploaders add around a title that say nothing about which recording it is. */
private val NOISE_WORDS = setOf(
    "official", "video", "audio", "music", "lyric", "lyrics", "visualizer", "visualiser", "hd", "hq", "4k", "mv",
    "feat", "ft", "featuring", "with", "the", "a", "topic", "vevo", "explicit", "clean", "version", "original",
)

/** Words that mean a different recording than the one wanted when the wanted title lacks them. */
private val VERSION_WORDS = setOf(
    "live", "remix", "rmx", "cover", "karaoke", "instrumental", "acoustic", "sped", "speed", "slowed", "reverb",
    "nightcore", "mashup", "8d", "bootleg", "flip", "edit", "demo", "remake", "tutorial", "reaction", "chopped",
)

private const val DURATION_TOLERANCE_MS = 6_000L
private const val DURATION_TOLERANCE_PERCENT = 4L

internal suspend fun <T : Any> racePrimaryWithFallbacks(
    primary: suspend () -> T?,
    fallbacks: List<suspend () -> T?>,
    racedCount: Int,
    graceMs: Long,
    onFallbackFailure: (index: Int, error: Throwable) -> Unit = { _, _ -> },
): Pair<T, Boolean>? = coroutineScope {
    val raced = fallbacks.take(racedCount.coerceAtLeast(0))
    val primaryJob = async { primary() }
    val racedJob = async { if (raced.isEmpty()) null else firstByPriority(raced, onFallbackFailure) }
    select<Unit> {
        primaryJob.onAwait { }
        racedJob.onAwait { }
    }
    if (primaryJob.isCompleted) {
        primaryJob.await()?.let { value ->
            racedJob.cancel()
            return@coroutineScope value to false
        }
        racedJob.await()?.let { return@coroutineScope it to true }
    } else {
        val fallbackValue = racedJob.await()
        if (fallbackValue == null) {
            primaryJob.await()?.let { return@coroutineScope it to false }
        } else {
            withTimeoutOrNull(graceMs) { primaryJob.await() }?.let { return@coroutineScope it to false }
            primaryJob.cancel()
            return@coroutineScope fallbackValue to true
        }
    }
    val remaining = fallbacks.drop(raced.size)
    if (remaining.isEmpty()) {
        null
    } else {
        firstByPriority(remaining) { index, error -> onFallbackFailure(index + raced.size, error) }?.let { it to true }
    }
}
