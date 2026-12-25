package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.common.TtmlLyrics
import com.tanos.inami.data.metadata.cleanLyricsText
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.sources.FoundLyrics
import com.tanos.inami.data.metadata.sources.LyricsRequest
import com.tanos.inami.data.metadata.sources.LyricsSource
import com.tanos.inami.model.LyricsAttribution
import com.tanos.inami.model.MetadataEnricherOption
import org.json.JSONObject

/** Community lyrics from [unison.betterlyrics.org](https://unison.betterlyrics.org/docs), often timed word by word. */
internal object UnisonLyrics : LyricsSource {
    override val label = "Unison"
    override val option = MetadataEnricherOption.LYRICS_UNISON
    override val rank = 4.6

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? {
        if (request.artist.isBlank() || request.track.isBlank()) return null
        val durationMs = request.playbackDurationMs?.takeIf { it > 0L }
        val url = buildString {
            append("https://unison.betterlyrics.org/lyrics?song=").append(request.track.metaEncoded())
            append("&artist=").append(request.artist.metaEncoded())
            if (durationMs != null) append("&duration=").append((durationMs + 500L) / 1_000L)
        }
        val json = http.getJson(url, mapOf("User-Agent" to request.userAgent), CALL_TIMEOUT_MS) ?: return null
        val data = json.takeIf { it.optBoolean("success") }?.optJSONObject("data") ?: return null
        val raw = data.optStr("lyrics") ?: return null
        val lyrics = when (data.optStr("format")) {
            "ttml" -> TtmlLyrics.toEnhancedLrc(raw)?.lyrics
            "lrc", "plain" -> raw.cleanLyricsText()
            else -> null
        }?.takeIf(String::isNotBlank) ?: return null
        return FoundLyrics(
            lyrics = if (lyrics.equals("instrumental", ignoreCase = true)) lyrics else data.attribution()?.attachTo(lyrics) ?: lyrics,
            title = data.optStr("song"),
            // The answer has no length, but Unison only matches recordings within two seconds of the one asked for.
            durationMs = durationMs,
            artist = data.optStr("artist"),
        )
    }

    private fun JSONObject.attribution(): LyricsAttribution? {
        val submitter = optJSONObject("submitter")
        return LyricsAttribution.unison(optStr("videoId") ?: return null, submitter?.optStr("displayName"), submitter?.optStr("keyId"))
    }

    private const val CALL_TIMEOUT_MS = 10_000L
}
