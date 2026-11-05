package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import java.util.Locale
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Picks the stored upload of a library song: official recording first, YouTube Music, then YouTube, then SoundCloud. */
internal object LibraryUploadPicker {

    data class Rank(
        val clean: Boolean,
        val plausibleLength: Boolean,
        val exact: Boolean,
        val official: Boolean,
        val tier: Int,
        val score: Float,
    ) : Comparable<Rank> {
        override fun compareTo(other: Rank): Int = compareValuesBy(
            this,
            other,
            Rank::clean,
            Rank::plausibleLength,
            Rank::exact,
            Rank::official,
            Rank::tier,
            Rank::score,
        )
    }

    fun rank(title: String, artist: String, candidate: RemoteTrack, targetDurationMs: Long = 0L): Rank? {
        if (candidate.backend == StreamSource.SOULSEEK || candidate.sourceUrl.isBlank()) return null
        if (isOtherVersion(title, candidate)) return null
        val score = TrackMatching.score(title, artist, targetDurationMs, candidate.title, candidate.artist, candidate.durationMs)
            ?.takeIf { it >= TrackMatching.DefaultMinimum }
            ?: return null
        val tier = when {
            candidate.backend == StreamSource.SOUNDCLOUD -> TIER_SOUNDCLOUD
            candidate.isYouTubeMusicSong() -> TIER_YOUTUBE_MUSIC_SONG
            else -> TIER_YOUTUBE
        }
        return Rank(
            clean = !creditsOthers(title, artist, candidate),
            plausibleLength = targetDurationMs > 0L || candidate.durationMs !in UNLIKELY_SONG_MS..Long.MAX_VALUE,
            exact = TrackMatching.coreWords(stripArtist(candidate.title, artist)) == TrackMatching.coreWords(stripArtist(title, artist)),
            official = tier == TIER_YOUTUBE_MUSIC_SONG || postedByArtist(artist, candidate.artist),
            tier = tier,
            score = score,
        )
    }

    fun isFinal(rank: Rank): Boolean =
        rank.clean && rank.exact && rank.tier == TIER_YOUTUBE_MUSIC_SONG && rank.score >= STRONG_MATCH

    fun isSettled(rank: Rank): Boolean =
        rank.clean && rank.plausibleLength && rank.exact && rank.official && rank.tier > TIER_SOUNDCLOUD

    // SoundCloud links often name the version the title leaves out (`hey-ya-radio-mix-club-mix` titled "Hey Ya!").
    internal fun isOtherVersion(title: String, candidate: RemoteTrack): Boolean =
        TrackMatching.isOtherVersion(title, candidate.title + " " + slugOf(candidate))

    private fun slugOf(candidate: RemoteTrack): String {
        if (candidate.backend != StreamSource.SOUNDCLOUD) return ""
        return candidate.sourceUrl.substringBefore('?').trimEnd('/').substringAfterLast('/').replace('-', ' ')
    }

    private fun stripArtist(title: String, artist: String): String {
        val normalized = TrackMatching.normalize(title)
        val lead = TrackMatching.normalize(artist)
        return if (lead.isNotEmpty() && normalized.startsWith(lead)) {
            normalized.removePrefix(lead).trimStart(' ', '-', ':', '|')
        } else {
            normalized
        }
    }


    private fun postedByArtist(artist: String, uploader: String?): Boolean {
        val name = uploader?.let(::channelKey)?.takeIf(String::isNotEmpty) ?: return false
        val wanted = channelKey(artist).takeIf(String::isNotEmpty) ?: return false
        return name == wanted || name.startsWith(wanted) || wanted.startsWith(name)
    }

    private fun channelKey(name: String): String = name.lowercase(Locale.ROOT)
        .replace(CHANNEL_SUFFIX, "")
        .filter(Char::isLetterOrDigit)

    private val CHANNEL_SUFFIX = Regex("""\s*-\s*topic\s*$|vevo\s*$|\s*official\s*$|\bmusic\s*$""")

    private fun creditsOthers(title: String, artist: String, candidate: RemoteTrack): Boolean {
        val target = "$title $artist".lowercase(Locale.ROOT)
        val upload = "${candidate.title} ${candidate.artist.orEmpty()}".lowercase(Locale.ROOT)
        return FEATURE.containsMatchIn(upload) && !FEATURE.containsMatchIn(target)
    }

    private fun RemoteTrack.isYouTubeMusicSong(): Boolean {
        val info = youtubeInfo ?: return false
        return info.resultType.equals("song", ignoreCase = true) || info.category.equals("songs", ignoreCase = true)
    }

    private val FEATURE = Regex("""\b(feat\.?|ft\.|featuring)\s""")
    private const val TIER_SOUNDCLOUD = 0
    private const val TIER_YOUTUBE = 1
    private const val TIER_YOUTUBE_MUSIC_SONG = 2
    private const val STRONG_MATCH = 0.9f
    private const val UNLIKELY_SONG_MS = 9L * 60_000L + 30_000L
}

/** Best upload from one search: done on a strong YouTube Music song, a short grace after a good YouTube one. */
internal suspend fun StreamingRepository.libraryUpload(
    title: String,
    artist: String,
    query: String,
    limit: Int,
    durationMs: Long = 0L,
    graceMs: Long = 600L,
    waitMs: Long = 5_000L,
): RemoteTrack? = coroutineScope {
    val batches = Channel<List<RemoteTrack>>(Channel.CONFLATED)
    val searching = launch {
        search(query, limit).collect { result -> (result as? InamiResult.Success)?.let { batches.send(it.data) } }
        batches.close()
    }
    var best: Pair<RemoteTrack, LibraryUploadPicker.Rank>? = null
    val deadline = System.nanoTime() / 1_000_000L + waitMs
    try {
        while (best?.second?.let(LibraryUploadPicker::isFinal) != true) {
            val left = deadline - System.nanoTime() / 1_000_000L
            val settled = best?.second?.let(LibraryUploadPicker::isSettled) == true
            val wait = if (settled) minOf(graceMs, left) else left
            if (wait <= 0L) break
            val batch = withTimeoutOrNull(wait) { batches.receiveCatching() }?.getOrNull() ?: break
            for (hit in batch) {
                val rank = LibraryUploadPicker.rank(title, artist, hit, durationMs) ?: continue
                if (best == null || rank > best.second) best = hit to rank
            }
        }
    } finally {
        searching.cancel()
    }
    best?.first
}
