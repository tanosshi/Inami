package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.data.metadata.cleanLyricsText
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.data.metadata.optStr
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import com.tanos.inami.data.metadata.fetchers.MetadataHttp

internal data class SourceLyrics(
    val lyrics: String,
    val title: String?,
    val durationMs: Long?,
    val artist: String?,
)

internal class WordSyncedSources {

    @Volatile
    private var preferredLyricsPlusServer: String = LYRICS_PLUS_SERVERS.first()

    fun betterLyrics(artist: String, track: String, durationMs: Long?, ua: String, http: MetadataHttp): SourceLyrics? {
        if (artist.isBlank() || track.isBlank()) return null
        val url = "https://lyrics-api.boidu.dev/getLyrics?s=${track.metaEncoded()}&a=${artist.metaEncoded()}" +
            durationMs.secondsParam("d")
        val ttml = http.getJson(url, jsonHeaders(ua), CALL_TIMEOUT_MS)?.optStr("ttml") ?: return null
        val converted = TtmlLyrics.toEnhancedLrc(ttml) ?: return null
        return SourceLyrics(converted.lyrics, track, converted.durationMs, null)
    }

    /**
     * LyricsPlus races Apple Music, QQ and Musixmatch word timings on its side. Its mirrors are asked in turn only
     * when one fails; a plain miss on one server is a miss everywhere.
     */
    fun lyricsPlus(artist: String, track: String, durationMs: Long?, isrc: String?, ua: String, http: MetadataHttp): SourceLyrics? {
        if (track.isBlank() && isrc == null) return null
        val query = buildString {
            append("title=").append(track.metaEncoded())
            append("&artist=").append(artist.metaEncoded())
            append(durationMs.secondsParam("duration"))
            isrc?.let { append("&isrc=").append(it) }
        }
        val servers = listOf(preferredLyricsPlusServer) + LYRICS_PLUS_SERVERS.filterNot { it == preferredLyricsPlusServer }
        for (server in servers) {
            val url = "$server/v2/lyrics/get?$query"
            val checkpoint = http.checkpoint()
            val json = http.getJson(url, jsonHeaders(ua), CALL_TIMEOUT_MS)
            if (json == null) {
                if (http.failuresSince(checkpoint).any { it.url == url && it.statusCode == 404 }) return null
                continue
            }
            preferredLyricsPlusServer = server
            return parseLyricsPlus(json, track)
        }
        return null
    }

    fun appleMusic(artist: String, track: String, durationMs: Long?, ua: String, http: MetadataHttp): SourceLyrics? {
        if (track.isBlank()) return null
        val term = "$artist $track".trim()
        val results = http.getJson(
            "https://itunes.apple.com/search?term=${term.metaEncoded()}&entity=song&limit=$APPLE_CANDIDATES",
            mapOf("User-Agent" to ua),
            CALL_TIMEOUT_MS,
        )?.optJSONArray("results") ?: return null
        val song = results.objects()
            .filter { it.optLong("trackId", 0L) > 0L }
            .maxByOrNull { entry ->
                metaSimilarity(track, entry.optStr("trackName").orEmpty()) +
                    metaSimilarity(artist, entry.optStr("artistName").orEmpty()) * 0.5 +
                    durationCloseness(entry.optLong("trackTimeMillis", 0L), durationMs) * 0.3
            } ?: return null
        val json = http.getJson(
            "https://lyrics.paxsenix.org/apple-music/lyrics?id=${song.optLong("trackId")}",
            jsonHeaders(ua),
            CALL_TIMEOUT_MS,
        ) ?: return null
        val lyrics = json.optStr("ttmlContent")?.let(TtmlLyrics::toEnhancedLrc)?.lyrics
            ?: (json.optStr("elrc") ?: json.optStr("lrc") ?: json.optStr("plain"))?.cleanLyricsText()
            ?: return null
        return SourceLyrics(
            lyrics = lyrics,
            title = song.optStr("trackName") ?: track,
            durationMs = song.optLong("trackTimeMillis", 0L).takeIf { it > 0L },
            artist = song.optStr("artistName"),
        )
    }

    private fun jsonHeaders(ua: String) = mapOf("User-Agent" to ua, "Accept" to "application/json")

    internal companion object {
        val LYRICS_PLUS_SERVERS = listOf("https://lyricsplus.binimum.org", "https://lyricsplus.prjktla.my.id")
        const val CALL_TIMEOUT_MS = 10_000L
        private const val APPLE_CANDIDATES = 10
        private const val DURATION_WINDOW_MS = 20_000.0

        /** LyricsPlus v2: `type` Word/Syllable carries `syllabus` timings, Line only line times, None plain text. */
        fun parseLyricsPlus(json: JSONObject, requestedTitle: String): SourceLyrics? {
            val lines = json.optJSONArray("lyrics")?.objects().orEmpty()
            if (lines.isEmpty()) return null
            val type = json.optStr("type")?.lowercase()
            val text = when (type) {
                "word", "syllable" -> lines.mapNotNull(::wordLine)
                "line" -> lines.mapNotNull { line ->
                    line.optStr("text")?.let { EnhancedLrc.lineStamp(line.optLong("time", 0L)) + it }
                }
                else -> lines.mapNotNull { it.optStr("text") }
            }.joinToString("\n").takeIf(String::isNotBlank) ?: return null
            val metadata = json.optJSONObject("metadata")
            return SourceLyrics(
                lyrics = text,
                title = metadata?.optStr("title") ?: requestedTitle,
                durationMs = null,
                artist = metadata?.optStr("artist"),
            )
        }

        private fun wordLine(line: JSONObject): String? {
            val start = line.optLong("time", 0L)
            val syllables = line.optJSONArray("syllabus")?.objects().orEmpty()
            if (syllables.isEmpty()) return line.optStr("text")?.let { EnhancedLrc.lineStamp(start) + it }
            val (backing, lead) = syllables.partition { it.optBoolean("isBackground", false) }
            return EnhancedLrc.line(
                lineStartMs = start,
                words = lead.map(::syllable),
                lineEndMs = line.optLong("duration", 0L).takeIf { it > 0L }?.let { start + it },
                background = backing.map(::syllable),
            )
        }

        private fun syllable(entry: JSONObject): EnhancedLrc.Word {
            val start = entry.optLong("time", 0L)
            return EnhancedLrc.Word(
                startMs = start,
                endMs = entry.optLong("duration", 0L).takeIf { it > 0L }?.let { start + it },
                text = entry.optString("text", ""),
            )
        }

        private fun durationCloseness(foundMs: Long, wantedMs: Long?): Double {
            if (foundMs <= 0L || wantedMs == null || wantedMs <= 0L) return 0.0
            return (1.0 - abs(foundMs - wantedMs) / DURATION_WINDOW_MS).coerceAtLeast(0.0)
        }

        private fun Long?.secondsParam(name: String): String =
            this?.takeIf { it > 0L }?.let { "&$name=${it / 1_000L}" }.orEmpty()

        private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)
    }
}
