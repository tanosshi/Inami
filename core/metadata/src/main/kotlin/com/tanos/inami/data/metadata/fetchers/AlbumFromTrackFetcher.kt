package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.model.ArtistCredit
import org.json.JSONArray
import org.json.JSONObject
import com.tanos.inami.data.metadata.optStr

data class AlbumFromTrack(
    val colName: String?,
    val songResult: JSONObject?,
    val confidence: Double = if (songResult != null) 1.0 else 0.5,
    val canonicalTitle: String? = songResult?.optStr("trackName"),
    val canonicalArtist: String? = songResult?.optStr("artistName"),
    val musicBrainzReleaseId: String? = null,
)

class AlbumFromTrackFetcher(
    private val http: MetadataHttp,
    private val mbRateLimit: suspend () -> Unit,
) {
    suspend fun fetch(
        artist: String,
        track: String,
        expectedDurationMs: Long? = null,
        allowItunes: Boolean = true,
        allowMusicBrainzFallback: Boolean = true,
    ): AlbumFromTrack? {
        if (artist.isBlank() && track.isBlank()) return null
        val ua = InamiConstants.USER_AGENT
        val primaryArtist = artist.substringBeforeContributorSeparator()
        if (allowItunes) {
            fetchItunes(primaryArtist, track, expectedDurationMs, ua)?.let { return it }
            if (!primaryArtist.equals(artist.trim(), ignoreCase = true)) {
                fetchItunes(artist.trim(), track, expectedDurationMs, ua)?.let { return it }
            }
        }
        return if (allowMusicBrainzFallback) fetchMusicBrainzFallback(artist, track, ua) else null
    }

    private fun fetchItunes(
        artist: String,
        track: String,
        expectedDurationMs: Long?,
        ua: String,
    ): AlbumFromTrack? {
        val term = "$artist $track".trim()
        if (term.isBlank()) return null
        val data = http.getJson(
            "https://itunes.apple.com/search?term=${term.metaEncoded()}&entity=song&limit=$ITUNES_RESULT_LIMIT",
            mapOf("User-Agent" to ua),
        )
        val best = selectBestItunesSong(
            results = data?.optJSONArray("results"),
            artist = artist,
            track = track,
            expectedDurationMs = expectedDurationMs,
        ) ?: return null
        return AlbumFromTrack(
            colName = best.result.optStr("collectionName"),
            songResult = best.result,
            confidence = best.confidence,
        )
    }

    private suspend fun fetchMusicBrainzFallback(
        artist: String,
        track: String,
        ua: String,
    ): AlbumFromTrack? {
        mbRateLimit()
        val query = "recording:\"${track.replace('"', ' ')}\""
        val url = "https://musicbrainz.org/ws/2/recording?query=${query.metaEncoded()}" +
            "&fmt=json&limit=$MUSICBRAINZ_RESULT_LIMIT&inc=artist-credits+releases+release-groups"
        val recordings = http.getJson(url, mapOf("User-Agent" to ua))
            ?.optJSONArray("recordings")
            ?: return null
        return (0 until recordings.length())
            .mapNotNull { recordings.optJSONObject(it) }
            .mapNotNull { recording ->
                val candidateTitle = recording.optStr("title") ?: return@mapNotNull null
                val candidateArtist = recording.optJSONArray("artist-credit")
                    ?.optJSONObject(0)
                    ?.optStr("name")
                    ?: return@mapNotNull null
                val titleScore = metaSimilarity(track.forItunesMatch(), candidateTitle.forItunesMatch())
                val artistScore = metaSimilarity(artist.forItunesMatch(), candidateArtist.forItunesMatch())
                if (titleScore < MIN_TITLE_SCORE || artistScore < MIN_MUSICBRAINZ_ARTIST_SCORE) {
                    return@mapNotNull null
                }
                val release = selectBestMusicBrainzRelease(recording.optJSONArray("releases"))
                val confidence = titleScore * 0.68 + artistScore * 0.32
                RankedMusicBrainzSong(
                    result = AlbumFromTrack(
                        colName = release?.first,
                        songResult = null,
                        confidence = confidence,
                        canonicalTitle = candidateTitle,
                        canonicalArtist = candidateArtist,
                        musicBrainzReleaseId = release?.second,
                    ),
                    rank = confidence + (release?.third ?: 0.0),
                )
            }
            .maxByOrNull(RankedMusicBrainzSong::rank)
            ?.result
    }

    private data class RankedMusicBrainzSong(
        val result: AlbumFromTrack,
        val rank: Double,
    )

    internal data class RankedSong(val result: JSONObject, val confidence: Double)

    internal companion object {
        const val ITUNES_RESULT_LIMIT = 15
        const val MUSICBRAINZ_RESULT_LIMIT = 20
        const val MIN_TITLE_SCORE = 0.70
        const val MIN_ARTIST_SCORE = 0.55
        const val MIN_MUSICBRAINZ_ARTIST_SCORE = 0.65

        internal val COMPILATION_KEYWORDS = listOf(
            "boiler room",
            "all tomorrow's parties",
            "monticello",
            "best of",
            "greatest hits",
            "compilation",
            "various artists",
            "collection",
            "remixed",
            "live at",
            "session",
        )

        fun selectBestItunesSong(
            results: JSONArray?,
            artist: String,
            track: String,
            expectedDurationMs: Long? = null,
        ): RankedSong? {
            if (results == null) return null
            return (0 until results.length())
                .mapNotNull { results.optJSONObject(it) }
                .mapNotNull { result ->
                    val candidateTitle = result.optStr("trackName") ?: return@mapNotNull null
                    val candidateArtist = result.optStr("artistName") ?: return@mapNotNull null
                    val titleScore = metaSimilarity(track.forItunesMatch(), candidateTitle.forItunesMatch())
                    val artistScore = metaSimilarity(artist.forItunesMatch(), candidateArtist.forItunesMatch())
                    if (titleScore < MIN_TITLE_SCORE || artistScore < MIN_ARTIST_SCORE) return@mapNotNull null
                    val baseConfidence = titleScore * 0.72 + artistScore * 0.28
                    val confidence = baseConfidence -
                        candidateTitle.extraVersionPenaltyComparedWith(track) -
                        result.compilationPenalty() -
                        result.durationPenalty(expectedDurationMs)
                    RankedSong(result, confidence.coerceAtLeast(0.0))
                }
                .maxByOrNull { it.confidence }
        }

        private fun selectBestMusicBrainzRelease(releases: JSONArray?): Triple<String, String?, Double>? {
            if (releases == null) return null
            return (0 until releases.length())
                .mapNotNull { releases.optJSONObject(it) }
                .mapNotNull { release ->
                    val title = release.optStr("title") ?: return@mapNotNull null
                    val releaseGroup = release.optJSONObject("release-group")
                    val secondaryTypes = releaseGroup?.optJSONArray("secondary-types")
                    val secondaryTypeNames = (0 until (secondaryTypes?.length() ?: 0))
                        .mapNotNull { secondaryTypes?.optString(it) }
                    val quality = buildList {
                        if (release.optStr("status").equals("Official", ignoreCase = true)) add(0.02)
                        if (releaseGroup?.optStr("primary-type").equals("Album", ignoreCase = true)) add(0.05)
                        if (secondaryTypeNames.isEmpty()) add(0.06)
                        if (secondaryTypeNames.none { it.equals("Compilation", ignoreCase = true) }) add(0.04)
                        if (secondaryTypeNames.none { it.equals("Live", ignoreCase = true) }) add(0.03)
                        if (secondaryTypeNames.none { it.equals("DJ-mix", ignoreCase = true) }) add(0.01)
                        if (secondaryTypeNames.none { it.equals("Remix", ignoreCase = true) }) add(0.01)
                    }.sum()
                    Triple(
                        title.canonicalMusicBrainzAlbum(),
                        release.optStr("id"),
                        quality,
                    )
                }
                .maxByOrNull { it.third }
        }
    }
}

internal fun String.substringBeforeContributorSeparator(): String = ArtistCredit.leadOn(this, CONTRIBUTOR_SEPARATOR)

private val CONTRIBUTOR_SEPARATOR = Regex("[&,]")

private fun String.forItunesMatch(): String = lowercase()
    .replace(Regex("\\b(feat(?:uring)?|ft|with)\\b.*$"), " ")
    .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
    .trim()
    .replace(Regex("\\s+"), " ")

private fun String.extraVersionPenaltyComparedWith(requestedTitle: String): Double {
    val requestedVersions = requestedTitle.versionLabels()
    val extraVersions = versionLabels() - requestedVersions
    return (extraVersions.size * 0.12).coerceAtMost(0.24)
}

private fun String.versionLabels(): Set<String> =
    Regex("\\(([^)]*)\\)|\\[([^]]*)]")
        .findAll(this)
        .map { match -> match.groupValues.drop(1).first(String::isNotBlank) }
        .map { label -> label.forItunesMatch() }
        .filter(String::isNotBlank)
        .toSet()

private fun JSONObject.durationPenalty(expectedDurationMs: Long?): Double {
    val expected = expectedDurationMs?.takeIf { it > 0L } ?: return 0.0
    val candidate = optLong("trackTimeMillis").takeIf { it > 0L } ?: return 0.0
    val tolerance = maxOf(15_000L, (expected * 0.08).toLong())
    val excess = (kotlin.math.abs(expected - candidate) - tolerance).coerceAtLeast(0L)
    return (excess.toDouble() / expected).coerceIn(0.0, 1.0) * 0.25
}

private fun JSONObject.compilationPenalty(): Double {
    val collection = optStr("collectionName")?.lowercase() ?: return 0.0
    val artist = optStr("artistName")?.lowercase() ?: ""
    var penalty = 0.0
    if (artist.contains("various artists")) penalty += 0.25
    
    val matchedKeywords = AlbumFromTrackFetcher.COMPILATION_KEYWORDS.count { collection.contains(it) }
    penalty += (matchedKeywords * 0.15).coerceAtMost(0.45)
    
    return penalty
}

private fun String.canonicalMusicBrainzAlbum(): String {
    val parts = split(':', limit = 2)
    if (parts.size != 2) return trim()
    val prefix = parts[0].trim()
    val suffix = parts[1].trim()
    return if (prefix.any { it.isLetterOrDigit() && it.code < 128 } && suffix.any { it.code > 127 }) {
        prefix
    } else {
        trim()
    }
}
