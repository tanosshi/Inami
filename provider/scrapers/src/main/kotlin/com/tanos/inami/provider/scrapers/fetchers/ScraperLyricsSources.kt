package com.tanos.inami.provider.scrapers.fetchers

import com.tanos.inami.data.metadata.cleanLyricsText
import com.tanos.inami.data.metadata.lastLyricsTimestampMs
import com.tanos.inami.data.metadata.metaEncoded
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.data.metadata.optStr
import com.tanos.inami.data.metadata.sources.FoundLyrics
import com.tanos.inami.data.metadata.sources.LyricsRequest
import com.tanos.inami.data.metadata.sources.LyricsSource
import com.tanos.inami.model.MetadataEnricherOption
import kotlin.math.abs
import org.json.JSONObject
import com.tanos.inami.data.metadata.fetchers.MetadataHttp

internal class NeteaseLyricsSource : LyricsSource {
    override val label = "NetEase"
    override val option = MetadataEnricherOption.LYRICS_NETEASE
    override val rank = 3.0

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? {
        val query = "${request.artist} ${request.track}".trim()
        if (query.isBlank()) return null
        val headers = mapOf("Referer" to "https://music.163.com/", "User-Agent" to request.userAgent)
        val searchUrl = "https://music.163.com/api/search/get?s=${query.metaEncoded()}&type=1&limit=1&offset=0"
        val searchData = http.getJson(searchUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
        val song = searchData.optJSONObject("result")?.optJSONArray("songs")?.optJSONObject(0) ?: return null
        val id = song.optLong("id", 0L).takeIf { it != 0L } ?: return null
        val lyricUrl = "https://music.163.com/api/song/lyric/v1?id=$id&lv=-1&kv=-1&tv=-1&rv=-1&yv=-1&ytv=-1&yrv=-1"
        val lyricData = http.getJson(lyricUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
        val title = song.optStr("name") ?: request.track
        val durationMs = song.optLong("duration", 0L).takeIf { it > 0L }
        val artist = song.optJSONArray("artists")?.optJSONObject(0)?.optStr("name")
        if (lyricData.optBoolean("pureMusic", false)) return FoundLyrics("instrumental", title, durationMs, artist)
        val wordSynced = lyricData.optJSONObject("yrc")?.optStr("lyric")?.let(WordSyncedLyrics::yrcToEnhancedLrc)
        val lyric = wordSynced ?: lyricData.optJSONObject("lrc")?.optStr("lyric") ?: return null
        val hasTimestamp = listOf("[00:", "[01:", "[02:", "[03:", "[04:").any { lyric.contains(it) }
        if (!hasTimestamp && lyric.isBlank()) return null
        return FoundLyrics(lyric.cleanLyricsText(), title, durationMs, artist)
    }
}

internal class QqLyricsSource : LyricsSource {
    override val label = "QQ Music"
    override val option = MetadataEnricherOption.LYRICS_QQ
    override val rank = 2.0

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? {
        val track = request.track
        val query = "${request.artist} $track".trim()
        if (query.isBlank()) return null
        val headers = mapOf("Referer" to "https://y.qq.com/", "User-Agent" to request.userAgent)
        val searchUrl = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp" +
            "?format=json&inCharset=utf8&outCharset=utf-8&platform=yqq.json&new_json=1&w=${query.metaEncoded()}"
        val searchBody = http.getText(searchUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
        val searchJson = runCatching { JSONObject(searchBody.stripJsonpWrapper()) }.getOrNull() ?: return null
        val list = searchJson.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list") ?: return null
        // QQ's ranking mixes covers/live cuts — pick the best of the first few by title similarity.
        var picked: JSONObject? = null
        var bestSimilarity = -1.0
        for (i in 0 until minOf(list.length(), 5)) {
            val entry = list.optJSONObject(i) ?: continue
            val entryTitle = entry.qqTitle() ?: continue
            val similarity = metaSimilarity(track, entryTitle)
            if (similarity > bestSimilarity) {
                bestSimilarity = similarity
                picked = entry
            }
        }
        val song = picked ?: return null
        val mid = song.optStr("mid") ?: song.optStr("songmid") ?: return null
        val lyricUrl = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg" +
            "?songmid=$mid&g_tk=5381&format=json&inCharset=utf8&outCharset=utf-8&nobase64=0"
        val lyricBody = http.getText(lyricUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
        val lyricJson = runCatching { JSONObject(lyricBody.stripJsonpWrapper()) }.getOrNull() ?: return null
        if (lyricJson.optInt("retcode", -1) != 0) return null
        val encoded = lyricJson.optStr("lyric") ?: return null
        val decoded = runCatching {
            String(java.util.Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        }.getOrNull() ?: return null
        val lyric = decoded.unescapeQqEntities().trim()
        val title = song.qqTitle() ?: track
        val durationMs = song.optLong("interval", 0L).takeIf { it > 0L }?.times(1_000L)
        val singer = song.optJSONArray("singer")?.optJSONObject(0)?.optStr("name")
        if (lyric.contains(QQ_INSTRUMENTAL_MARKER)) return FoundLyrics("instrumental", title, durationMs, singer)
        if (lyric.isBlank()) return null
        return FoundLyrics(lyric.cleanLyricsText(), title, durationMs, singer)
    }

    private fun JSONObject.qqTitle(): String? = optStr("title") ?: optStr("name") ?: optStr("songname")
}

internal class KugouLyricsSource : LyricsSource {
    override val label = "Kugou"
    override val option = MetadataEnricherOption.LYRICS_KUGOU
    override val rank = 3.5

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? {
        val artist = request.artist
        val track = request.track
        if (track.isBlank()) return null
        val keyword = if (artist.isBlank()) track else "$artist - $track"
        val headers = mapOf("User-Agent" to request.userAgent)
        val searchUrl = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${keyword.metaEncoded()}&duration=&hash="
        val candidates = http.getJson(searchUrl, headers, LYRIC_CALL_TIMEOUT_MS)?.optJSONArray("candidates") ?: return null
        val picked = (0 until minOf(candidates.length(), 5))
            .mapNotNull(candidates::optJSONObject)
            .filter { it.optStr("id") != null && it.optStr("accesskey") != null }
            .maxByOrNull { entry ->
                metaSimilarity(track, entry.optStr("song").orEmpty()) +
                    metaSimilarity(artist, entry.optStr("singer").orEmpty()) * 0.5
            } ?: return null
        val lyric = download(picked, "krc", headers, http)
            ?.let(WordSyncedLyrics::decodeKrc)
            ?.let(WordSyncedLyrics::krcToEnhancedLrc)
            ?: download(picked, "lrc", headers, http)?.let { encoded ->
                runCatching { String(java.util.Base64.getMimeDecoder().decode(encoded), Charsets.UTF_8) }.getOrNull()
            }?.removePrefix("﻿")?.trim()
            ?: return null
        val title = picked.optStr("song") ?: track
        val durationMs = picked.optLong("duration", 0L).takeIf { it > 0L }
        val singer = picked.optStr("singer")
        val plainText = WordSyncedLyrics.stripWordStamps(lyric)
        if (KUGOU_INSTRUMENTAL_MARKERS.any(plainText::contains)) return FoundLyrics("instrumental", title, durationMs, singer)
        if (lastLyricsTimestampMs(lyric) == null) return null
        return FoundLyrics(lyric.cleanLyricsText(), title, durationMs, singer)
    }

    private fun download(candidate: JSONObject, format: String, headers: Map<String, String>, http: MetadataHttp): String? {
        val url = "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=$format&charset=utf8" +
            "&id=${candidate.optStr("id")?.metaEncoded()}&accesskey=${candidate.optStr("accesskey")?.metaEncoded()}"
        return http.getJson(url, headers, LYRIC_CALL_TIMEOUT_MS)?.optStr("content")
    }
}

internal class LrcRedLyricsSource : LyricsSource {
    override val label = "lrc.red"
    override val option = MetadataEnricherOption.LYRICS_LRC_RED
    override val rank = 4.5

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? {
        val artist = request.artist
        val track = request.track
        if (track.isBlank()) return null
        val headers = mapOf("User-Agent" to request.userAgent)
        // lrc.red files are named by ISRC, so a known recording needs no search.
        request.recording()?.let { known ->
            http.getText("https://lrc.red/s/${known.isrc}.ttml", headers, LYRIC_CALL_TIMEOUT_MS)
                ?.let(TtmlLyrics::toEnhancedLrc)
                ?.let { converted ->
                    return FoundLyrics(
                        lyrics = converted.lyrics.cleanLyricsText(),
                        title = known.title,
                        durationMs = converted.durationMs ?: known.durationMs,
                        artist = known.artist,
                    )
                }
        }
        val query = "$track $artist".trim()
        val hits = http.getJson("https://lrc.red/search.json?q=${query.metaEncoded()}", headers, LYRIC_CALL_TIMEOUT_MS)
            ?.optJSONArray("hits") ?: return null
        val playbackDurationMs = request.playbackDurationMs
        val hit = (0 until minOf(hits.length(), LRC_RED_HIT_LIMIT))
            .mapNotNull(hits::optJSONObject)
            .filter { it.optStr("isrc")?.matches(ISRC) == true }
            .maxByOrNull { entry ->
                val durationCloseness = entry.lrcRedDurationMs()?.let { found ->
                    playbackDurationMs?.takeIf { it > 0 }?.let { wanted ->
                        (1.0 - abs(found - wanted).toDouble() / LRC_RED_DURATION_WINDOW_MS).coerceAtLeast(0.0)
                    }
                } ?: 0.0
                metaSimilarity(track, entry.optStr("title").orEmpty()) +
                    metaSimilarity(artist, entry.optStr("artist").orEmpty()) * 0.5 +
                    durationCloseness * 0.3
            } ?: return null
        val isrc = hit.optStr("isrc")
        // The TTML carries lrc.red's word timings; the LRC is only line-timed.
        val lrc = http.getText("https://lrc.red/s/$isrc.ttml", headers, LYRIC_CALL_TIMEOUT_MS)
            ?.let(TtmlLyrics::toEnhancedLrc)?.lyrics
            ?: http.getText("https://lrc.red/s/$isrc.lrc", headers, LYRIC_CALL_TIMEOUT_MS)
                ?.lineSequence()
                ?.joinToString("\n", transform = String::trimEnd)
                ?.takeIf(String::isNotBlank)
            ?: return null
        return FoundLyrics(lrc.cleanLyricsText(), hit.optStr("title") ?: track, hit.lrcRedDurationMs(), hit.optStr("artist"))
    }

    private fun JSONObject.lrcRedDurationMs(): Long? =
        optDouble("duration", 0.0).takeIf { it > 0.0 }?.times(1_000.0)?.toLong()
}

internal class GeniusLyricsSource : LyricsSource {
    override val label = "Genius"
    override val option = MetadataEnricherOption.LYRICS_GENIUS
    override val rank = 0.5

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? {
        val artist = request.artist
        val track = request.track
        if (track.isBlank()) return null
        val headers = mapOf("User-Agent" to request.userAgent, "Accept-Language" to "en-US,en;q=0.9")
        val query = "$artist $track".trim()
        val searchUrl = "https://genius.com/api/search/song?q=${query.metaEncoded()}&per_page=10"
        val hits = http.getJson(searchUrl, headers, LYRIC_CALL_TIMEOUT_MS)
            ?.optJSONObject("response")?.optJSONArray("sections")?.optJSONObject(0)?.optJSONArray("hits")
            ?: return null
        val song = (0 until hits.length())
            .mapNotNull { hits.optJSONObject(it)?.optJSONObject("result") }
            .filterNot { it.optStr("artist_names").orEmpty().startsWith(GENIUS_TRANSLATION_ACCOUNT_PREFIX) }
            .filter { it.optStr("url") != null }
            .maxByOrNull { result ->
                metaSimilarity(track, result.optStr("title").orEmpty()) +
                    metaSimilarity(artist, result.optStr("artist_names").orEmpty()) * 0.5
            } ?: return null
        val title = song.optStr("title") ?: track
        val songArtist = song.optStr("artist_names")
        if (song.optBoolean("instrumental", false)) return FoundLyrics("instrumental", title, null, songArtist)
        val html = http.getText(song.optStr("url") ?: return null, headers + ("Accept" to "text/html"), LYRIC_CALL_TIMEOUT_MS)
            ?: return null
        val lyric = extractGeniusLyrics(html) ?: return null
        return FoundLyrics(lyric.cleanLyricsText(), title, null, songArtist)
    }
}

internal class MusixmatchLyricsSource(private val session: MusixmatchSession) : LyricsSource {
    override val label = "Musixmatch"
    override val option = MetadataEnricherOption.LYRICS_MUSIXMATCH
    override val rank = 4.0

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? {
        if (request.track.isBlank()) return null
        val ua = request.userAgent
        val isrc = request.recording()?.isrc
        val token = session.token(ua, http) ?: return null
        val (found, unauthorized) = attempt(request, ua, token, isrc, http)
        if (found != null || !unauthorized) return found
        // Expired/blocked token — invalidate and retry once with a fresh one.
        session.invalidate()
        val fresh = session.token(ua, http, forceRefresh = true) ?: return null
        return attempt(request, ua, fresh, isrc, http).first
    }

    /** Returns lyrics + whether the body-level status was 401 (expired/blocked token). */
    private fun attempt(
        request: LyricsRequest,
        ua: String,
        token: String,
        isrc: String?,
        http: MetadataHttp,
    ): Pair<FoundLyrics?, Boolean> {
        val url = "https://apic-desktop.musixmatch.com/ws/1.1/macro.subtitles.get" +
            "?format=json&namespace=lyrics_richsynched&subtitle_format=lrc&app_id=web-desktop-app-v1.0" +
            "&q_artist=${request.artist.metaEncoded()}&q_track=${request.track.metaEncoded()}" +
            isrc?.let { "&track_isrc=$it" }.orEmpty() +
            "&usertoken=$token"
        val json = http.getJson(url, session.headers(ua), LYRIC_CALL_TIMEOUT_MS) ?: return null to false
        val status = json.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code", 0)
        if (status == 401) return null to true
        if (status != 200) return null to false
        val macro = json.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONObject("macro_calls") ?: return null to false

        val trackObj = macro.optJSONObject("matcher.track.get")
            ?.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("track")
        val durationMs = trackObj?.optLong("track_length", 0L)?.takeIf { it > 0L }?.times(1_000L)
        val matchedTitle = trackObj?.optStr("track_name") ?: request.track
        val matchedArtist = trackObj?.optStr("artist_name")
        if (trackObj?.optInt("instrumental", 0) == 1) {
            return FoundLyrics("instrumental", matchedTitle, durationMs, matchedArtist) to false
        }
        val synced = macro.optJSONObject("track.subtitles.get")
            ?.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONArray("subtitle_list")?.optJSONObject(0)
            ?.optJSONObject("subtitle")?.optStr("subtitle_body")
        val plain = macro.optJSONObject("track.lyrics.get")
            ?.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONObject("lyrics")?.optStr("lyrics_body")
        val raw = synced ?: plain ?: return null to false
        return FoundLyrics(raw.cleanLyricsText(), matchedTitle, durationMs, matchedArtist) to false
    }
}

internal class BetterLyricsSource(private val wordSynced: WordSyncedSources) : LyricsSource {
    override val label = "BetterLyrics"
    override val option = MetadataEnricherOption.LYRICS_BETTER_LYRICS
    override val rank = 4.8

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? =
        wordSynced.betterLyrics(request.artist, request.track, request.playbackDurationMs, request.userAgent, http)
            ?.toFound()
}

internal class LyricsPlusSource(private val wordSynced: WordSyncedSources) : LyricsSource {
    override val label = "LyricsPlus"
    override val option = MetadataEnricherOption.LYRICS_LYRICS_PLUS
    override val rank = 4.2

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? =
        wordSynced.lyricsPlus(
            request.artist,
            request.track,
            request.playbackDurationMs,
            request.recording()?.isrc,
            request.userAgent,
            http,
        )?.toFound()
}

internal class AppleMusicLyricsSource(private val wordSynced: WordSyncedSources) : LyricsSource {
    override val label = "Apple Music"
    override val option = MetadataEnricherOption.LYRICS_APPLE_MUSIC
    override val rank = 5.5

    override suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics? =
        wordSynced.appleMusic(request.artist, request.track, request.playbackDurationMs, request.userAgent, http)
            ?.toFound()
}

private fun SourceLyrics.toFound() = FoundLyrics(lyrics, title, durationMs, artist)

/** Per-HTTP-call timeout for lyric providers (OkHttp watchdog aborts hung blocking calls). */
internal const val LYRIC_CALL_TIMEOUT_MS = 10_000L

/** QQ returns this text as the "lyric" of instrumental tracks. */
private const val QQ_INSTRUMENTAL_MARKER = "此歌曲为没有填词的纯音乐，请您欣赏"

private const val LRC_RED_HIT_LIMIT = 10
private const val LRC_RED_DURATION_WINDOW_MS = 20_000.0
private val ISRC = Regex("[A-Z]{2}[A-Z0-9]{3}\\d{7}")

private val KUGOU_INSTRUMENTAL_MARKERS = listOf("纯音乐，请欣赏", "纯音乐,请欣赏", "此歌曲为没有填词的纯音乐")

/** Genius hosts community translations under accounts like "Genius Traducciones al Español". */
private const val GENIUS_TRANSLATION_ACCOUNT_PREFIX = "Genius "

private const val GENIUS_LYRICS_MARKER = "data-lyrics-container=\"true\""
private const val GENIUS_EXCLUDED_MARKER = "data-exclude-from-selection=\"true\""
private val DIV_TAG = Regex("<div\\b|</div>")
private val BR_TAG = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val ANY_TAG = Regex("<[^>]+>")
private val SECTION_HEADER = Regex("^\\[[^\\]]*]$")

/** Genius splits lyrics across several `data-lyrics-container` divs with nested divs inside. */
internal fun extractGeniusLyrics(html: String): String? {
    val parts = mutableListOf<String>()
    var index = html.indexOf(GENIUS_LYRICS_MARKER)
    while (index >= 0) {
        val divStart = html.lastIndexOf("<div", index)
        val range = html.balancedDivRange(divStart) ?: break
        parts += html.substring(range.first, range.second).withoutExcludedBlocks()
        index = html.indexOf(GENIUS_LYRICS_MARKER, range.third)
    }
    return parts.joinToString("\n")
        .replace(BR_TAG, "\n")
        .replace(ANY_TAG, "")
        .lineSequence()
        .map(String::trim)
        .filter { it.isNotEmpty() && !SECTION_HEADER.matches(it) }
        .joinToString("\n")
        .takeIf(String::isNotBlank)
}

private fun String.withoutExcludedBlocks(): String {
    var result = this
    while (true) {
        val marker = result.indexOf(GENIUS_EXCLUDED_MARKER)
        if (marker < 0) return result
        val start = result.lastIndexOf("<div", marker)
        val range = result.balancedDivRange(start) ?: return result
        result = result.removeRange(start, range.third)
    }
}

/** Inner start, inner end, and the index after the matching `</div>` of the div opening at [start]. */
private fun String.balancedDivRange(start: Int): Triple<Int, Int, Int>? {
    if (start < 0) return null
    val innerStart = indexOf('>', start).takeIf { it >= 0 }?.plus(1) ?: return null
    var depth = 1
    var match = DIV_TAG.find(this, innerStart)
    while (match != null) {
        depth += if (match.value == "</div>") -1 else 1
        if (depth == 0) return Triple(innerStart, match.range.first, match.range.last + 1)
        match = match.next()
    }
    return null
}

/** client_search_cp with format=json returns pure JSON, but strip a jsonp `callback(...)` wrapper defensively. */
private fun String.stripJsonpWrapper(): String {
    val trimmed = trim()
    if (trimmed.startsWith("{") || trimmed.startsWith("[")) return trimmed
    val start = trimmed.indexOf('(')
    val end = trimmed.lastIndexOf(')')
    return if (start in 0 until end) trimmed.substring(start + 1, end) else trimmed
}

private fun String.unescapeQqEntities(): String = this
    .replace("&apos;", "'")
    .replace("&quot;", "\"")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
