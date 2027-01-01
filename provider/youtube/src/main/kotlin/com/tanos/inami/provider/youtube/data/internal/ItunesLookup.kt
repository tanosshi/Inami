package com.tanos.inami.provider.youtube.data.internal

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.model.CatalogTrack
import com.tanos.inami.data.metadata.albumsAgree
import com.tanos.inami.data.metadata.creditsShareAct
import com.tanos.inami.data.internal.SoulseekMatching

@Singleton
class ItunesLookup @Inject constructor(
    private val client: OkHttpClient,
) {
    suspend fun canonicalArtist(artist: String): String? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        if (cleanArtist.isBlank()) return@withContext null
        val encoded = URLEncoder.encode(cleanArtist, "UTF-8")
        val url = "https://itunes.apple.com/search?term=$encoded&entity=musicArtist&limit=5"
        val body = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull() ?: return@withContext null

        val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull()
            ?: return@withContext null
        (0 until results.length())
            .asSequence()
            .mapNotNull { results.optJSONObject(it)?.optString("artistName")?.trim() }
            .filter { it.isNotBlank() }
            .firstOrNull { sharesSignificantTokens(cleanArtist, it) }
    }

    suspend fun albumTracks(artist: String, album: String): List<CatalogTrack> = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        if (cleanAlbum.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(listOf(cleanArtist, cleanAlbum).filter(String::isNotBlank).joinToString(" "), "UTF-8")
        val albums = requestJson("https://itunes.apple.com/search?term=$encoded&entity=album&limit=8")
            ?.optJSONArray("results")
        val collectionId = albums?.let { candidates ->
            (0 until candidates.length()).asSequence()
                .mapNotNull(candidates::optJSONObject)
                .firstOrNull { candidate ->
                    albumsAgree(cleanAlbum, candidate.optString("collectionName")) &&
                        (cleanArtist.isBlank() || creditsShareAct(cleanArtist, candidate.optString("artistName")))
                }
                ?.optLong("collectionId")
                ?.takeIf { it > 0L }
        }
        val results = collectionId?.let {
            requestJson("https://itunes.apple.com/lookup?id=$it&entity=song&limit=200")?.optJSONArray("results")
        }
        fun parse(source: org.json.JSONArray?) = if (source == null) emptyList() else {
            (0 until source.length()).mapNotNull { index ->
                val item = source.optJSONObject(index) ?: return@mapNotNull null
                if (item.optString("wrapperType") != "track") return@mapNotNull null
                if (!albumsAgree(cleanAlbum, item.optString("collectionName"))) return@mapNotNull null
                val title = item.optString("trackName").trim()
                val trackArtist = item.optString("artistName").trim().ifBlank { cleanArtist }
                if (cleanArtist.isNotBlank() && !creditsShareAct(cleanArtist, trackArtist)) return@mapNotNull null
                if (title.isBlank()) {
                    null
                } else {
                    CatalogTrack(title, trackArtist, item.optInt("trackNumber"), item.optLong("trackTimeMillis").coerceAtLeast(0L))
                }
            }
        }
        val tracks = parse(results).ifEmpty {
            parse(
                requestJson("https://itunes.apple.com/search?term=$encoded&entity=song&limit=200")
                    ?.optJSONArray("results"),
            )
        }
        tracks.sortedWith(compareBy<CatalogTrack> { it.trackNumber.takeIf { number -> number > 0 } ?: Int.MAX_VALUE }.thenBy { it.title })
    }

    /** The released recording, [ReleasedSong.Unknown] when the catalog doesn't have it, null when the catalog didn't answer. */
    suspend fun releasedSong(title: String, artist: String): ReleasedSong? = withContext(Dispatchers.IO) {
        val term = URLEncoder.encode("$artist $title".trim(), "UTF-8")
        val songs = requestJson("https://itunes.apple.com/search?term=$term&entity=song&limit=10", SONG_TIMEOUT_MS)?.optJSONArray("results")
            ?: return@withContext null
        (0 until songs.length()).asSequence().mapNotNull(songs::optJSONObject).firstOrNull { song ->
            val score = TrackMatching.score(title, artist, 0L, song.optString("trackName"), song.optString("artistName"), 0L)
            score != null && score >= TrackMatching.SameRecording
        }?.let { ReleasedSong(it.optLong("trackTimeMillis"), it.optString("collectionName").ifBlank { null }) } ?: ReleasedSong.Unknown
    }

    /** The request blocks its thread, so only its own time limit can end it early. */
    private fun requestJson(url: String, timeoutMs: Long = 0L): JSONObject? {
        val body = runCatching {
            val call = client.newCall(Request.Builder().url(url).build())
            if (timeoutMs > 0L) call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
            call.execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull() ?: return null
        return runCatching { JSONObject(body) }.getOrNull()
    }

    private fun sharesSignificantTokens(query: String, candidate: String): Boolean {
        val queryTokens = SoulseekMatching.tokenize(query).toSet()
        if (queryTokens.isEmpty()) return false
        val candidateTokens = SoulseekMatching.tokenize(candidate).toSet()
        if (candidateTokens.isEmpty()) return false
        val shared = queryTokens.count { candidateTokens.contains(it) }
        return shared.toDouble() / queryTokens.size >= 0.5
    }

    private companion object {
        const val SONG_TIMEOUT_MS = 5_000L
    }
}

/** What a catalog says about a song: its length (0 when unknown) and the album it is on. */
data class ReleasedSong(val lengthMs: Long, val album: String?) {
    companion object {
        val Unknown = ReleasedSong(0L, null)
    }
}
