package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.sources.AlbumCoverSource
import com.tanos.inami.data.metadata.sources.ArtistPageImageSource
import com.tanos.inami.data.metadata.sources.ListenerCountSource
import com.tanos.inami.data.metadata.sources.TranslationSource
import com.tanos.inami.data.metadata.sources.TranslationTrack
import com.tanos.inami.data.metadata.translation.UNKNOWN_LANGUAGE
import com.tanos.inami.data.metadata.translation.alignTranslated
import com.tanos.inami.data.metadata.translation.chunkLinesByBytes
import com.tanos.inami.data.metadata.translation.parseClients5Response
import com.tanos.inami.data.metadata.translation.parseGtxResponse
import com.tanos.inami.data.metadata.translation.parseGtxRomanization
import com.tanos.inami.data.metadata.translation.parseMozhiResponse
import com.tanos.inami.data.metadata.translation.parseMusixmatchTranslations
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.data.metadata.fetchers.ArtistImage
import com.tanos.inami.data.metadata.fetchers.MetadataHttp

/** Long batches were refused with HTTP 414; this keeps the encoded query well under Google's URL limit. */
private const val GTX_CHUNK_BYTES = 1_500
private const val READING_CHUNK_BYTES = 1_200
private const val READING_SEPARATOR = '|'

internal class GoogleGtxTranslation : TranslationSource {
    override val provider = TranslationProvider.GOOGLE_GTX

    override suspend fun translate(
        lines: List<String>,
        targetLang: String,
        track: TranslationTrack?,
        userAgent: String,
        http: MetadataHttp,
    ): List<String>? {
        val translated = ArrayList<String>(lines.size)
        for (chunk in chunkLinesByBytes(lines, GTX_CHUNK_BYTES)) {
            translated += translateChunk(chunk, targetLang, userAgent, http) ?: return null
        }
        val isolated = mutableMapOf<String, String?>()
        return translated.mapIndexed { index, line ->
            val original = lines[index]
            if (!shouldRetryCjkLine(original, line)) {
                line
            } else {
                if (!isolated.containsKey(original)) {
                    isolated[original] = request(original, targetLang, userAgent, http)?.trim()?.takeIf { it.isNotBlank() }
                }
                isolated[original] ?: line
            }
        }
    }

    /**
     * Google sometimes merges segments, so the batch comes back with fewer lines. Halving the batch until it aligns
     * costs a few requests; retrying every line on its own cost one request per lyric or comment line. A failed
     * request fails the whole translation instead of multiplying into more failing requests.
     */
    private fun translateChunk(lines: List<String>, target: String, ua: String, http: MetadataHttp): List<String>? {
        if (lines.all(String::isBlank)) return lines
        if (lines.size == 1) return listOf(request(lines[0], target, ua, http)?.trim() ?: return null)
        val blob = request(lines.joinToString("\n"), target, ua, http) ?: return null
        alignTranslated(lines, blob)?.let { return it }
        val middle = lines.size / 2
        val head = translateChunk(lines.subList(0, middle), target, ua, http) ?: return null
        val tail = translateChunk(lines.subList(middle, lines.size), target, ua, http) ?: return null
        return head + tail
    }

    private fun shouldRetryCjkLine(original: String, translated: String): Boolean {
        if (original.trim() != translated.trim()) return false
        var index = 0
        while (index < original.length) {
            val codePoint = Character.codePointAt(original, index)
            when (Character.UnicodeScript.of(codePoint)) {
                Character.UnicodeScript.HAN,
                Character.UnicodeScript.HIRAGANA,
                Character.UnicodeScript.KATAKANA,
                Character.UnicodeScript.HANGUL -> return true
                else -> Unit
            }
            index += Character.charCount(codePoint)
        }
        return false
    }

    private fun request(text: String, target: String, ua: String, http: MetadataHttp): String? {
        val url = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=auto&tl=${target.metaEncoded()}&dt=t&q=${text.metaEncoded()}"
        val body = http.getText(url, mapOf("User-Agent" to ua), TRANSLATION_TIMEOUT_MS) ?: return null
        return parseGtxResponse(body)
    }

    override suspend fun romanize(texts: List<String>, sourceLang: String, userAgent: String, http: MetadataHttp): List<String>? {
        val plain = texts.map { it.replace(READING_SEPARATOR, ' ') }
        val readings = ArrayList<String>(texts.size)
        for (chunk in chunkLinesByBytes(plain, READING_CHUNK_BYTES)) readings += readChunk(chunk, sourceLang, userAgent, http) ?: return null
        return readings
    }

    /** Readings lose the line breaks of Japanese, so a separator that survives stands between the lines. */
    private fun readChunk(texts: List<String>, sourceLang: String, ua: String, http: MetadataHttp): List<String>? {
        val source = if (sourceLang == UNKNOWN_LANGUAGE) "auto" else sourceLang
        val url = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=${source.metaEncoded()}&tl=en&dt=rm&q=${texts.joinToString("\n$READING_SEPARATOR\n").metaEncoded()}"
        val body = http.getText(url, mapOf("User-Agent" to ua), TRANSLATION_TIMEOUT_MS) ?: return null
        val blob = parseGtxRomanization(body) ?: return null
        val readings = blob.split(READING_SEPARATOR).map { it.replace('\n', ' ').trim().removePrefix("-") }
        if (readings.size == texts.size && readings.none(String::isEmpty)) return readings
        if (texts.size == 1) return null
        val middle = texts.size / 2
        val head = readChunk(texts.subList(0, middle), sourceLang, ua, http) ?: return null
        val tail = readChunk(texts.subList(middle, texts.size), sourceLang, ua, http) ?: return null
        return head + tail
    }
}

internal class GoogleChromeTranslation : TranslationSource {
    override val provider = TranslationProvider.GOOGLE_CLIENTS5

    override suspend fun translate(
        lines: List<String>,
        targetLang: String,
        track: TranslationTrack?,
        userAgent: String,
        http: MetadataHttp,
    ): List<String>? {
        val url = "https://clients5.google.com/translate_a/t" +
            "?client=dict-chrome-ex&sl=auto&tl=${targetLang.metaEncoded()}&q=${lines.joinToString("\n").metaEncoded()}"
        val body = http.getText(url, mapOf("User-Agent" to userAgent), TRANSLATION_TIMEOUT_MS) ?: return null
        val blob = parseClients5Response(body) ?: return null
        return alignTranslated(lines, blob)
    }
}

internal class MozhiTranslation : TranslationSource {
    override val provider = TranslationProvider.MOZHI

    override suspend fun translate(
        lines: List<String>,
        targetLang: String,
        track: TranslationTrack?,
        userAgent: String,
        http: MetadataHttp,
    ): List<String>? {
        val url = "https://mozhi.adminforge.de/api/translate" +
            "?engine=google&from=auto&to=${targetLang.metaEncoded()}&text=${lines.joinToString("\n").metaEncoded()}"
        val json = http.getJson(url, mapOf("User-Agent" to userAgent), TRANSLATION_TIMEOUT_MS) ?: return null
        val blob = parseMozhiResponse(json) ?: return null
        return alignTranslated(lines, blob)
    }
}

internal class MusixmatchTranslation(private val session: MusixmatchSession) : TranslationSource {
    override val provider = TranslationProvider.MUSIXMATCH

    override suspend fun translate(
        lines: List<String>,
        targetLang: String,
        track: TranslationTrack?,
        userAgent: String,
        http: MetadataHttp,
    ): List<String>? {
        if (track == null || track.title.isBlank()) return null
        val token = session.token(userAgent, http) ?: return null
        val headers = session.headers(userAgent)
        // Resolve the track_id via the same matcher call the lyrics fetch uses.
        val matchUrl = "https://apic-desktop.musixmatch.com/ws/1.1/macro.subtitles.get" +
            "?format=json&namespace=lyrics_richsynched&subtitle_format=lrc&app_id=web-desktop-app-v1.0" +
            "&q_artist=${track.artist.metaEncoded()}&q_track=${track.title.metaEncoded()}&usertoken=$token"
        val matchJson = http.getJson(matchUrl, headers, TRANSLATION_TIMEOUT_MS) ?: return null
        val trackId = matchJson.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONObject("macro_calls")?.optJSONObject("matcher.track.get")
            ?.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("track")
            ?.optLong("track_id", 0L)?.takeIf { it > 0L } ?: return null
        val crowdUrl = "https://apic-desktop.musixmatch.com/ws/1.1/crowd.track.translations.get" +
            "?translation_fields_set=minimal&selected_language=${targetLang.metaEncoded()}" +
            "&format=json&app_id=web-desktop-app-v1.0&usertoken=$token&track_id=$trackId"
        val crowdJson = http.getJson(crowdUrl, headers, TRANSLATION_TIMEOUT_MS) ?: return null
        val translations = parseMusixmatchTranslations(crowdJson)
        if (translations.isEmpty()) return null
        // Human translations are keyed by original line text; unmatched lines keep the original.
        return lines.map { line -> translations[line.trim()] ?: line }
    }
}

/** Bandcamp has no API: covers are read from the album page that the artist name and album title point at. */
internal class BandcampCovers : AlbumCoverSource {
    override val option = MetadataEnricherOption.COVERS_BANDCAMP
    override val label = "Bandcamp"

    override fun albumCover(artist: String, album: String, http: MetadataHttp): String? {
        if (artist.isBlank() || album.isBlank()) return null
        val host = artist.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (host.isBlank()) return null
        tryAlbum(host, album, http)?.let { return it }
        val cleaned = album.split("-").firstOrNull()?.trim()
        if (!cleaned.isNullOrBlank() && cleaned != album) {
            tryAlbum(host, cleaned, http)?.let { return it }
        }
        return null
    }

    private fun tryAlbum(host: String, album: String, http: MetadataHttp): String? {
        val slug = album.lowercase()
            .replace(Regex("[^a-z0-9\\s-]"), "")
            .trim()
            .replace(Regex("\\s+"), "-")
        if (slug.isBlank()) return null
        val url = "https://$host.bandcamp.com/album/$slug"
        val headers = mapOf(
            "User-Agent" to InamiConstants.USER_AGENT,
            "Accept" to "text/html",
            "Accept-Language" to "en-US,en;q=0.9",
        )
        val html = http.getText(url, headers) ?: return null
        if (html.contains("bio-pic placeholder")) return null
        return OG_IMAGE.find(html)?.groupValues?.getOrNull(1)
    }
}

internal class BandcampArtistImages : ArtistPageImageSource {
    override fun handles(pageUrl: String): Boolean = "bandcamp.com" in pageUrl.lowercase()

    override fun image(pageUrl: String, artistName: String, http: MetadataHttp): ArtistImage {
        if (artistName.length <= 3) {
            return ArtistImage(null, "bandcamp", "Probability of false positive too high for short name.")
        }
        val html = http.getText(pageUrl, mapOf("User-Agent" to InamiConstants.USER_AGENT))
            ?: return ArtistImage(null, "bandcamp", "Bandcamp fetch failed.")
        if (html.contains("bio-pic placeholder")) {
            return ArtistImage(null, "bandcamp", "Bandcamp page contains bio-pic placeholder.")
        }
        val match = OG_IMAGE.find(html)?.groupValues?.getOrNull(1)
        return if (match != null) {
            ArtistImage(match, "bandcamp", null)
        } else {
            ArtistImage(null, "bandcamp", "No og:image found on Bandcamp page.")
        }
    }
}

/** SoundCloud follower counts, read from the artist's public page. */
internal class SoundCloudFollowers : ListenerCountSource {
    override fun listeners(artistName: String, http: MetadataHttp): Long? {
        if (artistName.isBlank()) return null
        val urlName = artistName.replace(Regex("\\s+"), "-")
        val html = http.getText("https://soundcloud.com/$urlName", mapOf("User-Agent" to "Mozilla/5.0 (Mobile; Safari)"))
            ?: return null
        return FOLLOWERS.find(html)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }
}

private const val TRANSLATION_TIMEOUT_MS = 10_000L
private val OG_IMAGE = Regex("<meta property=\"og:image\" content=\"([^\"]+)\"")
private val FOLLOWERS = Regex("\"followers_count\":(\\d+)")
