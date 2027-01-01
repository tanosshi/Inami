package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.isOtherVersionOf
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RemoteTrack
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** What a stand-in must match: the artist and song title, after splitting and cleaning uploader clutter. */
internal data class StandInIdentity(val artist: String?, val title: String)

internal data class StandInRejection(val candidate: RemoteTrack, val reason: String)

internal data class StandInRanking(
    val candidates: List<RemoteTrack>,
    val rejections: List<StandInRejection>,
)

/**
 * Reads "Artist - Title (Official Audio)" when the track carries no artist field, so a stand-in search still has an
 * artist to verify against. Bracketed upload tags (lyrics, visualizer, feat...) are dropped from the title.
 */
internal fun standInIdentity(track: RemoteTrack): StandInIdentity {
    val title = cleanStandInTitle(track.title)
    val artist = track.artist
        ?.takeUnless { it.isBlank() || it.equals("Unknown", ignoreCase = true) }
        ?.let(ArtistCredit::primary)
    if (artist != null) return StandInIdentity(cleanStandInTitle(artist), title)
    val separator = ARTIST_TITLE_SEPARATOR.find(track.title) ?: return StandInIdentity(null, title)
    val parsedArtist = cleanStandInTitle(track.title.substring(0, separator.range.first))
    val parsedTitle = cleanStandInTitle(track.title.substring(separator.range.last + 1))
    return if (parsedArtist.isBlank() || parsedTitle.length < 2) {
        StandInIdentity(null, title)
    } else {
        StandInIdentity(parsedArtist, parsedTitle)
    }
}

/**
 * Uploads from another service that are close enough to play in place of [wanted], best first, with the reason every
 * rejected candidate failed. A stand-in must carry every word of the wanted title, credit the wanted artist in its
 * uploader or title, agree on duration when both are known, and add no word that marks a different recording.
 */
internal fun rankStandInsDetailed(wanted: RemoteTrack, candidates: List<RemoteTrack>): StandInRanking {
    val identity = standInIdentity(wanted)
    val titleWords = words(identity.title) - NOISE_WORDS
    if (titleWords.isEmpty()) return StandInRanking(emptyList(), emptyList())
    val artistWords = identity.artist?.let { words(it) - NOISE_WORDS }.orEmpty()
    // Without an artist to confirm, only a matching length tells two same-titled songs apart.
    if (artistWords.isEmpty() && wanted.durationMs <= 0L) return StandInRanking(emptyList(), emptyList())
    val accepted = mutableListOf<Pair<RemoteTrack, Long>>()
    val rejections = mutableListOf<StandInRejection>()
    for (candidate in candidates) {
        val candidateTitle = words(candidate.title)
        val candidateWords = candidateTitle + words(candidate.artist.orEmpty())
        val versionWord = (candidateTitle - titleWords - artistWords - NOISE_WORDS).firstOrNull { it in VERSION_WORDS }
        when {
            !candidateWords.containsAll(titleWords) ->
                rejections += StandInRejection(candidate, "title words ${titleWords - candidateWords} missing")
            !candidateWords.containsAll(artistWords) ->
                rejections += StandInRejection(candidate, "artist ${artistWords - candidateWords} not credited")
            candidate.isOtherVersionOf(wanted.title) -> rejections += StandInRejection(candidate, "different version")
            versionWord != null ->
                rejections += StandInRejection(candidate, "different version: \"$versionWord\"")
            !durationsAgree(wanted.durationMs, candidate.durationMs, required = artistWords.isEmpty()) ->
                rejections += StandInRejection(candidate, "duration ${candidate.durationMs / 1_000}s vs ${wanted.durationMs / 1_000}s")
            else -> accepted += candidate to durationGapMs(wanted.durationMs, candidate.durationMs)
        }
    }
    return StandInRanking(
        candidates = accepted.sortedWith(
            compareBy<Pair<RemoteTrack, Long>>(
                { it.second },
                { (words(it.first.title) - titleWords - artistWords - NOISE_WORDS).size },
            ),
        ).map { it.first },
        rejections = rejections,
    )
}

internal fun rankStandIns(wanted: RemoteTrack, candidates: List<RemoteTrack>): List<RemoteTrack> =
    rankStandInsDetailed(wanted, candidates).candidates

/** "Artist Title" for searching another service, or null when the track has no usable title. */
internal fun standInQuery(track: RemoteTrack): String? {
    val identity = standInIdentity(track)
    val title = identity.title.takeIf(String::isNotBlank) ?: return null
    return listOfNotNull(identity.artist?.takeIf(String::isNotBlank), title).joinToString(" ")
}

private fun cleanStandInTitle(text: String): String = text
    .replace(UPLOAD_TAGS, " ")
    .replace(WHITESPACE, " ")
    .trim()

private val ARTIST_TITLE_SEPARATOR = Regex("""\s+[-–—|]\s+|\s+by\s+""", RegexOption.IGNORE_CASE)
private val UPLOAD_TAGS = Regex(
    """[\(\[\{]\s*(?:official\s*(?:audio|video|music\s*video|visuali[sz]er)?|lyrics?|visuali[sz]er|audio|m/v|mv|hd|hq|4k|8k|feat\.?\s*[^\)\]\}]*)\s*[\)\]\}]""",
    RegexOption.IGNORE_CASE,
)
private val WHITESPACE = Regex("\\s+")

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
    return TrackMatching.sameLength(wantedMs, candidateMs)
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
