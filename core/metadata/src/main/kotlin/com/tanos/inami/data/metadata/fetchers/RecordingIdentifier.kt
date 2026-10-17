package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.creditsShareAct
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.data.metadata.optStr
import com.tanos.inami.data.metadata.titlesAgree
import org.json.JSONObject
import kotlin.math.abs

internal data class Recording(val isrc: String, val title: String, val artist: String, val durationMs: Long?)

/**
 * Names the recording being played by its ISRC through Deezer's search, which reports ISRCs inline. Lyrics sources
 * keyed by ISRC then skip their own fuzzy title search. Only an exact act, title and length agreement counts: a
 * wrong ISRC would hand over another recording's lyrics with full confidence.
 */
internal class RecordingIdentifier(private val http: MetadataHttp) {

    fun identify(artist: String, track: String, durationMs: Long?, ua: String): Recording? {
        if (artist.isBlank() || track.isBlank()) return null
        val url = "https://api.deezer.com/search?q=${"$artist $track".metaEncoded()}&limit=$CANDIDATES"
        val results = http.getJson(url, mapOf("User-Agent" to ua), CALL_TIMEOUT_MS)?.optJSONArray("data") ?: return null
        return (0 until results.length())
            .mapNotNull(results::optJSONObject)
            .mapNotNull { it.toRecording() }
            .filter { recording ->
                titlesAgree(track, recording.title) &&
                    creditsShareAct(artist, recording.artist) &&
                    lengthsAgree(durationMs, recording.durationMs)
            }
            .maxByOrNull { recording ->
                metaSimilarity(track, recording.title) - lengthGap(durationMs, recording.durationMs) / LENGTH_PENALTY_MS
            }
    }

    private fun JSONObject.toRecording(): Recording? {
        val isrc = optStr("isrc")?.uppercase()?.takeIf { ISRC.matches(it) } ?: return null
        return Recording(
            isrc = isrc,
            title = optStr("title") ?: return null,
            artist = optJSONObject("artist")?.optStr("name") ?: return null,
            durationMs = optLong("duration", 0L).takeIf { it > 0L }?.times(1_000L),
        )
    }

    private fun lengthsAgree(wantedMs: Long?, foundMs: Long?): Boolean =
        wantedMs == null || wantedMs <= 0L || foundMs == null || abs(wantedMs - foundMs) <= LENGTH_TOLERANCE_MS

    private fun lengthGap(wantedMs: Long?, foundMs: Long?): Double =
        if (wantedMs == null || wantedMs <= 0L || foundMs == null) 0.0 else abs(wantedMs - foundMs).toDouble()

    internal companion object {
        val ISRC = Regex("^[A-Z]{2}[A-Z0-9]{3}\\d{7}$")
        private const val CANDIDATES = 10
        private const val CALL_TIMEOUT_MS = 6_000L

        /** Deezer rounds to whole seconds and some uploads trim silence. */
        private const val LENGTH_TOLERANCE_MS = 3_000L
        private const val LENGTH_PENALTY_MS = 10_000.0
    }
}
