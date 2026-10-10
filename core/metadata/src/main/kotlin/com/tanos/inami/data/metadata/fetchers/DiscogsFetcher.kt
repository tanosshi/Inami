package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.isMetaUnknownArtist
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.data.metadata.optStr
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

data class DiscogsRelease(
    val genres: List<String>,
    val year: String?,
)

/**
 * Genres, styles and original year from Discogs' public database search. Anonymous search is limited to
 * 25 requests a minute, so calls are spaced and Discogs is skipped instead of queued once the wait grows long.
 */
class DiscogsFetcher(
    private val http: MetadataHttp,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val slotMutex = Mutex()
    private var nextSlotMs = 0L

    suspend fun fetch(artist: String, title: String, album: String): DiscogsRelease? {
        if (artist.isBlank() || artist.isMetaUnknownArtist()) return null
        val byAlbum = album.isNotBlank() && !album.equals(title, ignoreCase = true)
        val attempts = buildList {
            if (byAlbum) {
                add("type=master&artist=${artist.metaEncoded()}&release_title=${album.metaEncoded()}" to album)
                add("type=release&artist=${artist.metaEncoded()}&release_title=${album.metaEncoded()}" to album)
            }
            if (title.isNotBlank()) add("type=master&artist=${artist.metaEncoded()}&track=${title.metaEncoded()}" to null)
        }
        for ((query, expectedAlbum) in attempts.take(MAX_SEARCHES)) {
            val results = search(query) ?: return null
            pick(results, artist, expectedAlbum)?.let { return it }
        }
        return null
    }

    /** Null when Discogs is rate limited or unreachable, so no further attempts are made for this song. */
    private suspend fun search(query: String): JSONArray? {
        if (!awaitSlot()) return null
        val checkpoint = http.checkpoint()
        val json = http.getJson(
            "https://api.discogs.com/database/search?$query&per_page=$RESULT_LIMIT",
            mapOf("User-Agent" to InamiConstants.USER_AGENT, "Accept" to "application/vnd.discogs.v2+json"),
        )
        if (json == null) {
            if (http.failuresSince(checkpoint).any { it.statusCode == 429 }) {
                slotMutex.withLock { nextSlotMs = maxOf(nextSlotMs, nowMs() + RATE_LIMIT_COOLDOWN_MS) }
            }
            return null
        }
        return json.optJSONArray("results") ?: JSONArray()
    }

    private suspend fun awaitSlot(): Boolean {
        val wait = slotMutex.withLock {
            val now = nowMs()
            val slot = maxOf(now, nextSlotMs)
            if (slot - now > MAX_WAIT_MS) return false
            nextSlotMs = slot + MIN_INTERVAL_MS
            slot - now
        }
        if (wait > 0L) delay(wait)
        return true
    }

    private fun pick(results: JSONArray, artist: String, expectedAlbum: String?): DiscogsRelease? =
        (0 until results.length())
            .mapNotNull(results::optJSONObject)
            .mapNotNull { result -> result.matchScore(artist, expectedAlbum)?.let { result to it } }
            .maxByOrNull { (_, score) -> score }
            ?.first
            ?.toRelease()
            ?.takeIf { it.genres.isNotEmpty() || it.year != null }

    /** Discogs titles read "Artist - Release"; artists with name clashes carry a "(2)" suffix. */
    private fun JSONObject.matchScore(artist: String, expectedAlbum: String?): Double? {
        val fullTitle = optStr("title") ?: return null
        val foundArtist = fullTitle.substringBefore(" - ").replace(DISAMBIGUATION, "").removeSuffix("*").trim()
        val foundRelease = fullTitle.substringAfter(" - ", "").trim()
        val artistScore = metaSimilarity(artist, foundArtist)
        if (artistScore < MIN_ARTIST_SCORE) return null
        if (expectedAlbum == null) return artistScore
        val albumScore = metaSimilarity(expectedAlbum, foundRelease)
        if (albumScore < MIN_ALBUM_SCORE) return null
        return artistScore + albumScore
    }

    private fun JSONObject.toRelease(): DiscogsRelease = DiscogsRelease(
        genres = (strings("style") + strings("genre"))
            .map(String::lowercase)
            .distinct()
            .take(MAX_GENRES),
        year = optStr("year")?.takeIf { it.length == 4 && it.toIntOrNull()?.let { year -> year > 0 } == true },
    )

    private fun JSONObject.strings(name: String): List<String> {
        val array = optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optString(it).trim().takeIf(String::isNotBlank) }
    }

    private companion object {
        val DISAMBIGUATION = Regex("""\s*\(\d+\)$""")
        const val RESULT_LIMIT = 5
        const val MAX_SEARCHES = 2
        const val MAX_GENRES = 5
        const val MIN_ARTIST_SCORE = 0.6
        const val MIN_ALBUM_SCORE = 0.6
        const val MIN_INTERVAL_MS = 2_500L
        const val MAX_WAIT_MS = 10_000L
        const val RATE_LIMIT_COOLDOWN_MS = 60_000L
    }
}
