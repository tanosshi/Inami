package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.isMetaUnknownArtist
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.data.metadata.optStr
import org.json.JSONObject

/** Full-resolution scans from the Cover Art Archive, found through MusicBrainz release groups. */
class CoverArtArchiveFetcher(
    private val http: MetadataHttp,
    private val musicBrainzRateLimit: suspend () -> Unit,
) {
    suspend fun fetchAlbum(artist: String, album: String): ArtworkResult {
        if (album.isBlank()) return EMPTY
        val ua = InamiConstants.USER_AGENT
        val knownArtist = artist.takeUnless { it.isBlank() || it.isMetaUnknownArtist() }
        val query = buildString {
            append("releasegroup:\"").append(album.luceneSafe()).append('"')
            knownArtist?.let { append(" AND artist:\"").append(it.luceneSafe()).append('"') }
        }
        musicBrainzRateLimit()
        val groups = http.getJson(
            "https://musicbrainz.org/ws/2/release-group?query=${query.metaEncoded()}&fmt=json&limit=$SEARCH_LIMIT",
            mapOf("User-Agent" to ua),
        )?.optJSONArray("release-groups") ?: return EMPTY
        val matches = (0 until groups.length())
            .mapNotNull(groups::optJSONObject)
            .mapNotNull { group -> group.optStr("id")?.let { id -> id to group.matchScore(knownArtist, album) } }
            .filter { (_, score) -> score >= MIN_MATCH_SCORE }
            .sortedByDescending { (_, score) -> score }
            .take(MAX_COVER_ATTEMPTS)
        for ((id, _) in matches) {
            frontCover("release-group", id, ua)?.let { return ArtworkResult(it, SOURCE, null) }
        }
        return EMPTY
    }

    fun fetchRelease(releaseId: String): ArtworkResult {
        if (releaseId.isBlank()) return EMPTY
        return frontCover("release", releaseId, InamiConstants.USER_AGENT)
            ?.let { ArtworkResult(it, SOURCE, null) }
            ?: EMPTY
    }

    private fun frontCover(entity: String, id: String, ua: String): String? = http.finalUrl(
        "https://coverartarchive.org/$entity/${id.metaEncoded()}/front-1200",
        mapOf("User-Agent" to ua),
    )

    private fun JSONObject.matchScore(artist: String?, album: String): Double {
        val titleScore = metaSimilarity(album, optStr("title").orEmpty())
        if (artist == null) return titleScore
        val credits = optJSONArray("artist-credit")
        val credited = (0 until (credits?.length() ?: 0))
            .mapNotNull { credits?.optJSONObject(it)?.let { credit -> credit.optStr("name") ?: credit.optJSONObject("artist")?.optStr("name") } }
            .joinToString(" ")
        val artistScore = if (credited.isBlank()) 0.0 else metaSimilarity(artist, credited)
        return if (artistScore < MIN_ARTIST_SCORE) 0.0 else titleScore * 0.7 + artistScore * 0.3
    }

    private fun String.luceneSafe(): String = replace(LUCENE_SPECIAL, " ").trim()

    private companion object {
        val EMPTY = ArtworkResult(null, null, null)
        val LUCENE_SPECIAL = Regex("""[+\-&|!(){}\[\]^"~*?:\\/]""")
        const val SOURCE = "Cover Art Archive"
        const val SEARCH_LIMIT = 5
        const val MAX_COVER_ATTEMPTS = 2
        const val MIN_MATCH_SCORE = 0.8
        const val MIN_ARTIST_SCORE = 0.5
    }
}
