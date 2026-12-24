package com.tanos.inami.provider.youtube.data.internal

import android.util.Log
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.AdaptiveRepository
import com.tanos.inami.data.internal.SoulseekTrackInfo
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.searchWordsMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Names streamed uploads from music catalogs so iTunes is not asked for every song.
 *
 * Songs are split between two lanes by a stable hash of the song:
 * - iTunes names one half; when it misses, Spotify (unless benched) gets a try.
 * - Spotify takes the other half. Three failed Spotify calls in a row sit Spotify out for an hour
 *   (longer if Spotify asks), and iTunes names that lane meanwhile. The bench follows Adapt Inami to me:
 *   with adaptation off every Spotify song still tries Spotify first.
 *
 * LyricsPlus used to lead the first lane; its catalog search took ~6 s per uncached query, past
 * [SOURCE_TIMEOUT_MS], so it lost nearly every race and was dropped.
 */
@Singleton
internal class TrackNamer @Inject constructor(
    private val spotify: SpotifyNameSource,
    private val adaptive: AdaptiveRepository,
) {
    private val spotifyFailures = AtomicInteger(0)
    private val spotifyBenchedUntil = AtomicLong(0L)

    suspend fun name(
        key: String,
        info: SoulseekTrackInfo,
        durationSeconds: Int?,
        itunes: suspend () -> CoverMatch?,
    ): CoverMatch? {
        val query = catalogQuery(info)
        if (query.isEmpty()) return itunes()
        val lane = if (VERSIONED.containsMatchIn(info.title) && !spotifyBenched()) Lane.SPOTIFY else laneOf(key)
        val named = if (lane == Lane.ITUNES) {
            itunes() ?: spotifyUnlessBenched(query, info, durationSeconds)
        } else {
            spotifyLane(query, info, durationSeconds, itunes)
        }
        val refined = if (named != null && named.displayTitle == null && VERSIONED.containsMatchIn(named.title) && !spotifyBenched()) {
            ask(spotify, "${ArtistCredit.primary(named.artist)} ${named.title}", info, durationSeconds) ?: named
        } else {
            named
        }
        val dashed = refined?.let { match -> match.displayTitle?.let { match } ?: match.copy(displayTitle = lastFmDashed(match.title)) }
        return dashed.also { SearchTrace.record("NAME", lane, info.artist, info.title, durationSeconds ?: 0, it?.title, it?.artist, it?.durationMs ?: 0) }
    }

    /** The catalog's songs for the listener's own words; empty while Spotify is benched or failing. */
    suspend fun songsFor(typed: String): List<CoverMatch> =
        if (spotifyBenched()) emptyList() else candidates(spotify, typed).orEmpty()

    private suspend fun spotifyLane(
        query: String,
        info: SoulseekTrackInfo,
        durationSeconds: Int?,
        itunes: suspend () -> CoverMatch?,
    ): CoverMatch? {
        if (spotifyBenched()) return itunes()
        return ask(spotify, query, info, durationSeconds) ?: itunes()
    }

    private suspend fun spotifyUnlessBenched(query: String, info: SoulseekTrackInfo, durationSeconds: Int?): CoverMatch? =
        if (spotifyBenched()) null else ask(spotify, query, info, durationSeconds)

    private fun spotifyBenched(): Boolean =
        adaptive.state.value.enabled && System.currentTimeMillis() < spotifyBenchedUntil.get()

    private suspend fun ask(
        source: CatalogNameSource,
        query: String,
        info: SoulseekTrackInfo,
        durationSeconds: Int?,
    ): CoverMatch? = candidates(source, query)?.firstOrNull { accepts(info, durationSeconds, it) }

    private suspend fun candidates(source: CatalogNameSource, query: String): List<CoverMatch>? {
        val candidates = try {
            withTimeoutOrNull(SOURCE_TIMEOUT_MS) { source.search(query) } ?: throw java.io.IOException("timed out")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // A cancelled lookup interrupts its call (OkHttp: "retry interrupted"). That is not Spotify failing;
            // counting it benched Spotify for an hour after one burst of cancelled searches.
            currentCoroutineContext().ensureActive()
            if (source === spotify) spotifyFailed(error)
            Log.i(TAG, "${source.label} could not name \"$query\": ${error.message}")
            return null
        }
        if (source === spotify) spotifyFailures.set(0)
        return candidates
    }

    private fun spotifyFailed(error: Exception) {
        val failures = spotifyFailures.incrementAndGet()
        if (failures < SPOTIFY_STRIKES || !adaptive.state.value.enabled) return
        val askedFor = (error as? CatalogRateLimitedException)?.retryAfterMs ?: 0L
        spotifyBenchedUntil.set(System.currentTimeMillis() + maxOf(SPOTIFY_BENCH_MS, askedFor))
        spotifyFailures.set(0)
        Log.i(TAG, "Spotify failed $failures times in a row; iTunes names its songs for the next ${maxOf(SPOTIFY_BENCH_MS, askedFor) / 60_000} min")
    }

    private enum class Lane { ITUNES, SPOTIFY }

    private val VERSIONED = Regex("\\s[-–—]\\s|[(\\[]")

    private fun laneOf(key: String) = if (key.hashCode() and 1 == 0) Lane.ITUNES else Lane.SPOTIFY

    internal companion object {
        private val STAGE_CLIP = Regex(
            "\\b(?:music\\s*core|inkigayo|m\\s?countdown|music\\s*bank|show\\s*champion|comeback\\s*stage|the\\s+show|" +
                "fan\\s*cam|focus\\s*cam|stage\\s*cam)\\b|인기가요|뮤직뱅크|음악중심",
            RegexOption.IGNORE_CASE,
        )
        private val LABEL_CHANNEL = Regex("\\b(records|recordings|music|entertainment)\\b", RegexOption.IGNORE_CASE)
        private const val LABEL_MIN_TITLE_WORDS = 3
        private const val TAG = "TrackNamer"
        private const val SOURCE_TIMEOUT_MS = 6_000L
        private const val SPOTIFY_STRIKES = 3
        private const val SPOTIFY_BENCH_MS = 60 * 60_000L
        private const val SHORTER_TOLERANCE_MS = 15_000L
        private const val VIDEO_EXTRA_MS = 90_000L
        private const val ARTIST_MATCH_RATIO = 0.5
        private const val TITLE_COVER_RATIO = 0.6
        private val BRACKETED = Regex("[(\\[][^)\\]]*[)\\]]")
        private val EDIT_BRACKET = Regex("[(\\[][^)\\]]*\\b(edit|mix|refix|vip|cut)\\s*[)\\]]", RegexOption.IGNORE_CASE)
        private val VERSION_BRACKET = Regex("[(\\[]([^)\\]]*?)\\s*\\b(?:ver\\.?|version)\\s*[)\\]]", RegexOption.IGNORE_CASE)
        private val PLAIN_VERSION_WORDS = setOf(
            "official", "full", "original", "album", "single", "mv", "m", "v", "music", "video", "audio", "lyrics", "lyric", "hd", "hq",
            "4k", "the", "long", "studio", "main", "explicit", "clean",
        )
        private val NATIVE_VERSION = Regex("[^\\s()\\[\\]（）【】]{1,20}(?<!フル)(?:バージョン|ヴァージョン)")
        private val PACKAGING_WORDS = setOf(
            "official", "mv", "m", "v", "music", "video", "audio", "lyrics", "lyric", "visualizer", "hd", "hq", "4k",
            "dance", "practice", "performance", "mirrored", "teaser", "clip", "full", "ver", "version",
        )
        private val FEATURE_CREDIT = Regex("""[(\[]\s*(?:(?:feat|ft)\.|(?:feat|ft|featuring|with)\s)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
        private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

        private fun words(text: String): List<String> = text.lowercase().split(NON_WORD).filter(String::isNotEmpty)

        /**
         * A catalog row may rename an upload only when it is the same recording: its title words are all in the
         * upload, its artist appears in the uploader or the upload title (label channels credit the group in the
         * title), and its length agrees, allowing a music video to run longer than the song.
         */
        // A label channel's name only misleads catalog search.
        fun catalogQuery(info: SoulseekTrackInfo): String =
            listOfNotNull(info.artist?.takeUnless { LABEL_CHANNEL.containsMatchIn(it) }, info.title).joinToString(" ").trim()

        fun accepts(info: SoulseekTrackInfo, durationSeconds: Int?, candidate: CoverMatch): Boolean {
            // Same versions only (remix, live, Japanese ver.); the upload's extra words (hangul name, "OFFICIAL MV") may stay unmatched.
            if (TrackMatching.variantsOf(info.title) != TrackMatching.variantsOf(candidate.title)) return false
            // A broadcast stage or fancam is not the studio song, however close its length (dance practices still are).
            if (STAGE_CLIP.containsMatchIn(info.title) && !STAGE_CLIP.containsMatchIn(candidate.title)) return false
            // "(Plexi. Edit)" or "(Club Mix)" is not the plain song.
            val editWords = EDIT_BRACKET.findAll(info.title).map { it.groupValues[1].lowercase() }.toSet()
            if (editWords.isNotEmpty() && !words(candidate.title).containsAll(editWords)) return false
            // "(豚乙女 Ver.)" is another act's version; "(Full Ver.)" is only packaging.
            val versionWords = VERSION_BRACKET.findAll(info.title).flatMap { words(it.groupValues[1]) }.filter { it !in PLAIN_VERSION_WORDS }.toSet()
            if (versionWords.isNotEmpty() && !words(candidate.title).toSet().containsAll(versionWords)) return false
            // "(⑨周年バージョン)" names its own recording as well.
            if (NATIVE_VERSION.findAll(info.title).any { it.value !in candidate.title }) return false
            val uploadMs = durationSeconds?.takeIf { it > 0 }?.times(1000L)
            if (TypedCatalog.spells(info.artist.orEmpty(), info.title, candidate)) {
                return uploadMs == null || lengthsAgree(uploadMs, candidate.durationMs)
            }
            val candidateTitle = words(FEATURE_CREDIT.replace(candidate.title, " "))
            val uploadWords = words("${info.artist.orEmpty()} ${info.title}").toSet()
            if (candidateTitle.isNotEmpty() && candidateTitle.any { !uploadWords.containsLoosely(it) }) return false
            if (!coversUploadTitle(info, candidate)) return false
            // "Dark Circus Woods" is another song than "Dark Woods Circus".
            val uploadTitle = words(info.title)
            if (candidateTitle != uploadTitle && candidateTitle.sorted() == uploadTitle.sorted()) return false
            val leadArtist = words(ArtistCredit.primary(candidate.artist))
            if (leadArtist.isEmpty() || leadArtist.count { uploadWords.containsLoosely(it) }.toDouble() / leadArtist.size < ARTIST_MATCH_RATIO) {
                // A label channel never names the act; the full title and the length must vouch instead.
                val labelUpload = LABEL_CHANNEL.containsMatchIn(info.artist.orEmpty())
                val lengthVouches = uploadMs != null && candidate.durationMs > 0L && lengthsAgree(uploadMs, candidate.durationMs)
                // YouTube Music credits "Groovin' Magic" to the featured singer alone ("Nino"); the catalog's full
                // credit "ROUND TABLE featuring Nino" still names her, and the length must agree.
                val featuredUpload = words(ArtistCredit.primary(info.artist.orEmpty())).let { upload ->
                    upload.isNotEmpty() && words(candidate.artist).toSet().let { credit -> upload.all { credit.containsLoosely(it) } }
                }
                if (!(featuredUpload && lengthVouches) && !(labelUpload && lengthVouches && candidateTitle.size >= LABEL_MIN_TITLE_WORDS)) {
                    return false
                }
            }
            val uploadLead = words(ArtistCredit.primary(info.artist.orEmpty())).toSet()
            val fullCredit = words(candidate.artist).toSet()
            if (leadArtist.size < uploadLead.size && uploadLead.containsAll(leadArtist) && !fullCredit.containsAll(uploadLead)) return false
            return uploadMs == null || lengthsAgree(uploadMs, candidate.durationMs)
        }

        /**
         * The catalog title says most of what the upload's title says, so "Imposter" cannot name "Imposter
         * Syndrome". Credits, packaging words ("Official MV", "Dance Practice") and brackets do not count.
         */
        fun coversUploadTitle(info: SoulseekTrackInfo, candidate: CoverMatch): Boolean {
            val credited = words("${info.artist.orEmpty()} ${candidate.artist}").toSet()
            val core = words(BRACKETED.replace(info.title, " ")).filter { it !in credited && it !in PACKAGING_WORDS }
            if (core.isEmpty()) return true
            val catalog = words(candidate.title).toSet()
            return core.count { catalog.containsLoosely(it) }.toDouble() / core.size >= TITLE_COVER_RATIO
        }

        private fun Set<String>.containsLoosely(word: String): Boolean = word in this || any { searchWordsMatch(word, it) }

        /**
         * A music video may run up to 90 s longer than the song (intro, outro); a re-upload may be up to 15 s
         * shorter (trimmed silence, a cut ending). Sped-up copies are told apart by their version tags, not here.
         */
        fun lengthsAgree(uploadMs: Long, catalogMs: Long): Boolean {
            if (uploadMs <= 0L || catalogMs <= 0L) return true
            return (uploadMs - catalogMs) in -SHORTER_TOLERANCE_MS..VIDEO_EXTRA_MS
        }
    }
}
