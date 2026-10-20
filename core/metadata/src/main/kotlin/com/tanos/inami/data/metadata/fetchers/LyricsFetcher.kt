package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.DURATION_TOLERANCE_MS
import com.tanos.inami.data.metadata.adjustOnlineLyrics
import com.tanos.inami.data.metadata.cleanLyricsText
import com.tanos.inami.data.metadata.isSpeedVariant
import com.tanos.inami.data.metadata.lastLyricsTimestampMs
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.data.metadata.metaEncoded
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import com.tanos.inami.data.metadata.optStr
import kotlin.math.abs
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.isInstrumentalPlaceholderLyrics

data class OnlineLyricsResult(
    val lyrics: String,
    val normalTrackDurationMs: Long? = null,
    val attempts: List<com.tanos.inami.model.LyricsSourceAttempt> = emptyList(),
)

class LyricsFetcher internal constructor(
    private val http: MetadataHttp,
    private val musixmatch: MusixmatchSession = MusixmatchSession(http),
) {
    constructor(http: MetadataHttp) : this(http, MusixmatchSession(http))

    private val wordSynced = WordSyncedSources(http)
    private val recordingIdentifier = RecordingIdentifier(http)

    suspend fun fetch(
        artist: String,
        track: String,
        playbackDurationMs: Long? = null,
        normalTrackDurationMs: Long? = null,
        onLyricsUpdate: suspend (String) -> Unit = {},
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): String? = fetchDetailed(
        artist = artist,
        track = track,
        playbackDurationMs = playbackDurationMs,
        normalTrackDurationMs = normalTrackDurationMs,
        onLyricsUpdate = onLyricsUpdate,
        enabledOptions = enabledOptions,
    ).lyrics

    suspend fun fetchDetailed(
        artist: String,
        track: String,
        playbackDurationMs: Long? = null,
        normalTrackDurationMs: Long? = null,
        onLyricsUpdate: suspend (String) -> Unit = {},
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): FetchedLyrics = coroutineScope {
        if (artist.isBlank() && track.isBlank()) return@coroutineScope FetchedLyrics(null, emptyList())
        val ua = randomBrowserUserAgent()
        val shortenedArtist = artist.substringBefore(',').trim()
            .takeIf { it.isNotBlank() && it != artist.trim() }
        val providers = Provider.entries.filter { enabledOptions == null || it.option in enabledOptions }
        val searches = mutableListOf<ProviderSearch>()
        val completedCandidates = mutableListOf<LyricsCandidate>()
        var bestDeliveredScore = Double.NEGATIVE_INFINITY

        // Speed-variant requests (slowed/sped/nightcore/…) legitimately mismatch catalog titles,
        // so only they may use candidates below the similarity floor.
        val requestIsVariant = isSpeedVariant(track) || isSpeedVariant(artist)

        // Identified once, on first demand, and shared by every source that looks lyrics up by ISRC. A speed
        // variant is never the catalog recording, so it is not identified at all.
        val identification = async(Dispatchers.IO, start = CoroutineStart.LAZY) {
            if (requestIsVariant) null else runCatching {
                recordingIdentifier.identify(artist, track, playbackDurationMs, ua)
            }.getOrNull()
        }
        val recording: suspend () -> Recording? = {
            withTimeoutOrNull(RECORDING_WAIT_MS) { identification.await() }
        }
        val unidentified: suspend () -> Recording? = { null }

        fun accept(candidate: LyricsCandidate): Boolean =
            !com.tanos.inami.model.isRawLyricsPayload(candidate.lyrics) &&
                (requestIsVariant || metaSimilarity(track, candidate.title.orEmpty()) >= MIN_LYRICS_SIMILARITY) &&
                LyricsMatchGate.numbersAgree(track, candidate.title) &&
                LyricsMatchGate.artistAgrees(artist, candidate.artist) &&
                (requestIsVariant || LyricsMatchGate.durationAgrees(playbackDurationMs, candidate.durationMs, null))

        // Synced lyrics that fit the song come first, then unsynced ones, and lines timed past the end of the song
        // only when nothing else was found.
        fun tier(candidate: LyricsCandidate): Int {
            val lastLyricMs = lastLyricsTimestampMs(candidate.lyrics) ?: return TIER_UNSYNCED
            val overruns = !requestIsVariant && !LyricsMatchGate.durationAgrees(playbackDurationMs, null, lastLyricMs)
            return if (overruns) TIER_OVERRUNNING else TIER_SYNCED
        }

        fun consensusDurationMs(): Long? = completedCandidates.mapNotNull { it.durationMs }
            .sorted().takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }

        fun consensusLyricEndMs(): Long? = completedCandidates.mapNotNull { lastLyricsTimestampMs(it.lyrics) }
            .sorted().takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }

        fun launch(provider: Provider, searchArtist: String, shortened: Boolean) {
            // Split work/waiter: search() is blocking OkHttp I/O, so the waiter enforces a hard
            // per-provider deadline the select loop can observe even if the call hangs (the
            // per-call OkHttp timeout then reaps the abandoned request).
            val work = async(Dispatchers.IO) {
                http.abortOnCancel {
                    runCatching {
                        search(provider, searchArtist, track, ua, playbackDurationMs, if (shortened) unidentified else recording)
                    }.getOrNull()
                }
            }
            searches += ProviderSearch(
                provider = provider,
                shortened = shortened,
                work = work,
                result = async {
                    withTimeoutOrNull(PROVIDER_TIMEOUT_MS) { work.await() }
                        ?: run {
                            if (!work.isCompleted) http.markInconclusive()
                            work.cancel()
                            null
                        }
                },
            )
        }

        providers.forEach { launch(it, artist, shortened = false) }

        try {
            while (searches.isNotEmpty()) {
                val (completed, candidate) = select<Pair<ProviderSearch, LyricsCandidate?>> {
                    searches.forEach { search ->
                        search.result.onAwait { search to it }
                    }
                }
                searches.remove(completed)
                if (candidate != null) {
                    completedCandidates += candidate
                    // Progressive delivery: whenever a fitting synced candidate beats everything
                    // delivered so far, overwrite the lyrics immediately — a slower provider
                    // with a better match wins mid-race instead of only at the end. Unsynced and
                    // overrunning lyrics are held back: a synced match may still arrive.
                    if (accept(candidate) && tier(candidate) == TIER_SYNCED) {
                        val score = candidate.score(
                            requestedTitle = track,
                            playbackDurationMs = playbackDurationMs,
                            normalDurationMs = normalTrackDurationMs,
                            consensusDurationMs = consensusDurationMs(),
                            consensusLyricEndMs = consensusLyricEndMs(),
                        )
                        if (score > bestDeliveredScore) {
                            bestDeliveredScore = score
                            onLyricsUpdate(candidate.adjusted(playbackDurationMs, normalTrackDurationMs, track, false))
                        }
                    }
                }

                // Eager shortened-artist retry: each provider retries with the truncated artist
                // as soon as ITS OWN full-name attempt settles (LRCLIB always retries — its
                // shortened result can outscore the full one; others only when they found nothing).
                if (shortenedArtist != null && !completed.shortened &&
                    (completed.provider == Provider.LRCLIB || candidate == null)
                ) {
                    launch(completed.provider, shortenedArtist, shortened = true)
                }
            }
            val consensusDuration = consensusDurationMs()
            val consensusLyricEnd = consensusLyricEndMs()
            // Gate BEFORE the synced-preference fallback, otherwise ifEmpty would re-admit
            // the rejected low-similarity candidates.
            val accepted = completedCandidates.filter(::accept)
            val selectableCandidates = accepted.groupBy(::tier).minByOrNull { it.key }?.value.orEmpty()
            val best = selectableCandidates.maxByOrNull { candidate ->
                candidate.score(
                    requestedTitle = track,
                    playbackDurationMs = playbackDurationMs,
                    normalDurationMs = normalTrackDurationMs,
                    consensusDurationMs = consensusDuration,
                    consensusLyricEndMs = consensusLyricEnd,
                )
            }
            // One entry per provider we tried: its best title-match accuracy, and whether
            // it produced usable lyrics.
            val attempts = providers.map { provider ->
                val candidate = completedCandidates.filter { it.provider == provider }
                    .maxByOrNull { metaSimilarity(track, it.title.orEmpty()) }
                val accuracy = candidate?.let { (metaSimilarity(track, it.title.orEmpty()) * 100).toInt() } ?: 0
                com.tanos.inami.model.LyricsSourceAttempt(
                    source = provider.label,
                    matched = candidate != null && provider == best?.provider,
                    accuracyPercent = accuracy,
                )
            }
            best?.let {
                val reference = best.durationMs
                    ?: playbackDurationMs?.takeIf { isSpeedVariant(best.title.orEmpty()) }
                    ?: normalTrackDurationMs
                    ?: consensusDuration
                val uncertain = playbackDurationMs != null && reference == null && isSpeedVariant(track)
                FetchedLyrics(
                    lyrics = best.adjusted(playbackDurationMs, reference, track, uncertain),
                    providers = listOf(best.provider.label),
                    attempts = attempts,
                )
            } ?: FetchedLyrics(null, emptyList(), attempts)
        } finally {
            // Note: coroutineScope still waits for cancelled work children, but each is bounded
            // by the per-call OkHttp timeout; onLyricsUpdate has already delivered by then.
            searches.forEach {
                it.result.cancel()
                it.work.cancel()
            }
            identification.cancel()
        }
    }

    private suspend fun search(
        provider: Provider,
        artist: String,
        track: String,
        ua: String,
        playbackDurationMs: Long?,
        recording: suspend () -> Recording?,
    ): LyricsCandidate? =
        when (provider) {
            Provider.LRCLIB -> getLrcLib(artist, track, ua)
            Provider.VOCADB -> getVocaDb(artist, track, ua)
            Provider.NETEASE -> getNetease(artist, track, ua)
            Provider.QQ -> getQq(artist, track, ua)
            Provider.MUSIXMATCH -> getMusixmatch(artist, track, ua, recording()?.isrc)
            Provider.KUGOU -> getKugou(artist, track, ua)
            Provider.GENIUS -> getGenius(artist, track, ua)
            Provider.LRC_RED -> getLrcRed(artist, track, ua, playbackDurationMs, recording)
            Provider.BETTER_LYRICS -> wordSynced.betterLyrics(artist, track, playbackDurationMs, ua)?.toCandidate(provider)
            Provider.LYRICS_PLUS -> wordSynced.lyricsPlus(artist, track, playbackDurationMs, recording()?.isrc, ua)
                ?.toCandidate(provider)
            Provider.APPLE_MUSIC -> wordSynced.appleMusic(artist, track, playbackDurationMs, ua)?.toCandidate(provider)
        }?.let { candidate ->
            // Any provider (or one relaying another) can answer an instrumental with a stand-in line.
            if (isInstrumentalPlaceholderLyrics(candidate.lyrics)) candidate.copy(lyrics = "instrumental") else candidate
        }

    private fun SourceLyrics.toCandidate(provider: Provider): LyricsCandidate =
        LyricsCandidate(lyrics, title, durationMs, provider, artist)

    private fun getLrcLib(artist: String, track: String, ua: String): LyricsCandidate? {
        if (artist.isBlank() || track.isBlank()) return null
        val url = "https://lrclib.net/api/get?artist_name=${artist.metaEncoded()}&track_name=${track.metaEncoded()}"
        val json = http.getJson(url, mapOf("User-Agent" to ua), LYRIC_CALL_TIMEOUT_MS) ?: return null
        if (json.optInt("statusCode", 0) == 404) return null
        val foundArtist = json.optStr("artistName")
        if (json.optBoolean("instrumental", false)) {
            return LyricsCandidate(
                lyrics = "instrumental",
                title = json.optStr("trackName"),
                durationMs = json.optLong("duration").takeIf { it > 0 }?.times(1_000L),
                provider = Provider.LRCLIB,
                artist = foundArtist,
            )
        }
        val synced = json.optStr("syncedLyrics")?.replace("\r\n", "\n")?.trim()
        val plain = json.optStr("plainLyrics")?.replace("\r\n", "\n")?.trim()
        if (synced == "INSTRUMENTAL" || plain == "INSTRUMENTAL") {
            return LyricsCandidate(
                lyrics = "instrumental",
                title = json.optStr("trackName"),
                durationMs = json.optLong("duration").takeIf { it > 0 }?.times(1_000L),
                provider = Provider.LRCLIB,
                artist = foundArtist,
            )
        }
        val raw = synced ?: plain ?: return null
        return LyricsCandidate(
            lyrics = raw.cleanLyricsText(),
            title = json.optStr("trackName") ?: track,
            durationMs = json.optLong("duration").takeIf { it > 0 }?.times(1_000L),
            provider = Provider.LRCLIB,
            artist = foundArtist,
        )
    }

    private fun getNetease(artist: String, track: String, ua: String): LyricsCandidate? {
        val query = "$artist $track".trim()
        if (query.isBlank()) return null
        val headers = mapOf("Referer" to "https://music.163.com/", "User-Agent" to ua)
        val searchUrl = "https://music.163.com/api/search/get?s=${query.metaEncoded()}&type=1&limit=1&offset=0"
        val searchData = http.getJson(searchUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
        val song = searchData.optJSONObject("result")?.optJSONArray("songs")?.optJSONObject(0) ?: return null
        val id = song.optLong("id", 0L).takeIf { it != 0L } ?: return null
        val lyricUrl = "https://music.163.com/api/song/lyric/v1?id=$id&lv=-1&kv=-1&tv=-1&rv=-1&yv=-1&ytv=-1&yrv=-1"
        val lyricData = http.getJson(lyricUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
        if (lyricData.optBoolean("pureMusic", false)) {
            return LyricsCandidate(
                lyrics = "instrumental",
                title = song.optStr("name") ?: track,
                durationMs = song.optLong("duration", 0L).takeIf { it > 0L },
                provider = Provider.NETEASE,
                artist = song.optJSONArray("artists")?.optJSONObject(0)?.optStr("name"),
            )
        }
        val wordSynced = lyricData.optJSONObject("yrc")?.optStr("lyric")?.let(WordSyncedLyrics::yrcToEnhancedLrc)
        val lyric = wordSynced ?: lyricData.optJSONObject("lrc")?.optStr("lyric") ?: return null
        val hasTimestamp = listOf("[00:", "[01:", "[02:", "[03:", "[04:").any { lyric.contains(it) }
        if (!hasTimestamp && lyric.isBlank()) return null
        return LyricsCandidate(
            lyrics = lyric.cleanLyricsText(),
            title = song.optStr("name") ?: track,
            durationMs = song.optLong("duration", 0L).takeIf { it > 0L },
            provider = Provider.NETEASE,
            artist = song.optJSONArray("artists")?.optJSONObject(0)?.optStr("name"),
        )
    }

    private fun getVocaDb(artist: String, track: String, ua: String): LyricsCandidate? {
        if (track.isBlank()) return null
        val searches = buildList<Pair<String?, String>> {
            if (artist.isNotBlank()) {
                add(artist to track)
                add(track to artist)
            }
            add(null to track)
        }.distinct()
        return searches.firstNotNullOfOrNull { (searchArtist, searchTrack) ->
            getVocaDbAttempt(searchArtist, searchTrack, ua)
        }
    }

    internal fun fetchVocaDbLyrics(artist: String, track: String, userAgent: String): String? =
        getVocaDb(artist, track, userAgent)?.lyrics

    private fun getVocaDbAttempt(artist: String?, track: String, ua: String): LyricsCandidate? {
        if (track.isBlank()) return null
        val headers = mapOf("User-Agent" to ua)
        val artistIds: List<Int?> = if (artist.isNullOrBlank()) {
            listOf(null)
        } else {
            val artistUrl = "https://vocadb.net/api/artists?query=${artist.metaEncoded()}&allowBaseVoicebanks=true&maxResults=10&preferAccurateMatches=false"
            val artistJson = http.getJson(artistUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
            val artistItems = artistJson.optJSONArray("items") ?: return null
            buildList<Int> {
                for (i in 0 until artistItems.length()) {
                    val id = artistItems.optJSONObject(i)?.optInt("id", -1) ?: continue
                    if (id != -1) add(id)
                }
            }.ifEmpty { return null }
        }

        var songId = -1
        var matchedTitle: String? = null
        var matchedArtist: String? = null
        for (artistId in artistIds) {
            val artistConstraint = artistId?.let { "&artistId%5B%5D=$it" }.orEmpty()
            val songUrl = "https://vocadb.net/api/songs?query=${track.metaEncoded()}&start=0&maxResults=10$artistConstraint"
            val songJson = http.getJson(songUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: continue
            val songItem = songJson.optJSONArray("items")?.optJSONObject(0) ?: continue
            songId = songItem.optInt("id", -1)
            matchedTitle = songItem.optStr("name")
            matchedArtist = songItem.optStr("artistString")
            if (songId != -1) break
        }
        if (songId == -1) return null

        val lyricsUrl = "https://vocadb.net/api/songs/$songId?fields=Lyrics"
        val lyricsJson = http.getJson(lyricsUrl, headers, LYRIC_CALL_TIMEOUT_MS) ?: return null
        val lyricsArray = lyricsJson.optJSONArray("lyrics") ?: return null
        if (lyricsArray.length() == 0) return null

        val lyricsList = mutableListOf<JSONObject>()
        for (i in 0 until lyricsArray.length()) {
            lyricsArray.optJSONObject(i)?.let(lyricsList::add)
        }

        val parts = mutableListOf<JSONObject>()
        lyricsList.firstOrNull {
            it.optString("translationType").equals("Original", ignoreCase = true)
        }?.let(parts::add)
        lyricsList.firstOrNull {
            it.optString("translationType").contains("Romanized", ignoreCase = true)
        }?.let(parts::add)
        parts.addAll(
            lyricsList.filter {
                it.optString("translationType").contains("Translation", ignoreCase = true)
            },
        )
        if (parts.isEmpty()) return null

        val lyrics = parts.mapNotNull { item ->
            val value = item.optString("value").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val cultureCodes = mutableListOf<String>()
            val codes = item.optJSONArray("cultureCodes")
            if (codes != null) {
                for (i in 0 until codes.length()) {
                    codes.optString(i).takeIf { it.isNotBlank() }?.let(cultureCodes::add)
                }
            }
            val culture = cultureCodes.takeIf { it.isNotEmpty() }
                ?.joinToString(", ", prefix = " (", postfix = ")")
                .orEmpty()
            "=== ${item.optString("translationType", "Lyrics")}$culture ===\n${value.cleanLyricsText()}"
        }.joinToString("\n\n\n")
        if (lyrics.isBlank()) return null

        return LyricsCandidate(
            lyrics = lyrics,
            title = matchedTitle ?: track,
            durationMs = lyricsJson.optLong("lengthSeconds", 0L).takeIf { it > 0L }?.times(1_000L),
            provider = Provider.VOCADB,
            artist = matchedArtist,
        )
    }

    private fun getQq(artist: String, track: String, ua: String): LyricsCandidate? {
        val query = "$artist $track".trim()
        if (query.isBlank()) return null
        val headers = mapOf("Referer" to "https://y.qq.com/", "User-Agent" to ua)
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
        if (lyric.contains(QQ_INSTRUMENTAL_MARKER)) {
            return LyricsCandidate("instrumental", title, durationMs, Provider.QQ, singer)
        }
        if (lyric.isBlank()) return null
        return LyricsCandidate(lyric.cleanLyricsText(), title, durationMs, Provider.QQ, singer)
    }

    private fun JSONObject.qqTitle(): String? =
        optStr("title") ?: optStr("name") ?: optStr("songname")

    private fun getKugou(artist: String, track: String, ua: String): LyricsCandidate? {
        if (track.isBlank()) return null
        val keyword = if (artist.isBlank()) track else "$artist - $track"
        val headers = mapOf("User-Agent" to ua)
        val searchUrl = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=${keyword.metaEncoded()}&duration=&hash="
        val candidates = http.getJson(searchUrl, headers, LYRIC_CALL_TIMEOUT_MS)?.optJSONArray("candidates") ?: return null
        val picked = (0 until minOf(candidates.length(), 5))
            .mapNotNull(candidates::optJSONObject)
            .filter { it.optStr("id") != null && it.optStr("accesskey") != null }
            .maxByOrNull { entry ->
                metaSimilarity(track, entry.optStr("song").orEmpty()) +
                    metaSimilarity(artist, entry.optStr("singer").orEmpty()) * 0.5
            } ?: return null
        val lyric = kugouDownload(picked, "krc", headers)
            ?.let(WordSyncedLyrics::decodeKrc)
            ?.let(WordSyncedLyrics::krcToEnhancedLrc)
            ?: kugouDownload(picked, "lrc", headers)?.let { encoded ->
                runCatching { String(java.util.Base64.getMimeDecoder().decode(encoded), Charsets.UTF_8) }.getOrNull()
            }?.removePrefix("﻿")?.trim()
            ?: return null
        val title = picked.optStr("song") ?: track
        val durationMs = picked.optLong("duration", 0L).takeIf { it > 0L }
        val singer = picked.optStr("singer")
        val plainText = WordSyncedLyrics.stripWordStamps(lyric)
        if (KUGOU_INSTRUMENTAL_MARKERS.any(plainText::contains)) {
            return LyricsCandidate("instrumental", title, durationMs, Provider.KUGOU, singer)
        }
        if (lastLyricsTimestampMs(lyric) == null) return null
        return LyricsCandidate(lyric.cleanLyricsText(), title, durationMs, Provider.KUGOU, singer)
    }

    private suspend fun getLrcRed(
        artist: String,
        track: String,
        ua: String,
        playbackDurationMs: Long?,
        recording: suspend () -> Recording?,
    ): LyricsCandidate? {
        if (track.isBlank()) return null
        val headers = mapOf("User-Agent" to ua)
        // lrc.red files are named by ISRC, so a known recording needs no search.
        recording()?.let { known ->
            http.getText("https://lrc.red/s/${known.isrc}.ttml", headers, LYRIC_CALL_TIMEOUT_MS)
                ?.let(TtmlLyrics::toEnhancedLrc)
                ?.let { converted ->
                    return LyricsCandidate(
                        lyrics = converted.lyrics.cleanLyricsText(),
                        title = known.title,
                        durationMs = converted.durationMs ?: known.durationMs,
                        provider = Provider.LRC_RED,
                        artist = known.artist,
                    )
                }
        }
        val query = "$track $artist".trim()
        val hits = http.getJson("https://lrc.red/search.json?q=${query.metaEncoded()}", headers, LYRIC_CALL_TIMEOUT_MS)
            ?.optJSONArray("hits") ?: return null
        val hit = (0 until minOf(hits.length(), LRC_RED_HIT_LIMIT))
            .mapNotNull(hits::optJSONObject)
            .filter { it.optStr("isrc")?.matches(RecordingIdentifier.ISRC) == true }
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
        return LyricsCandidate(
            lyrics = lrc.cleanLyricsText(),
            title = hit.optStr("title") ?: track,
            durationMs = hit.lrcRedDurationMs(),
            provider = Provider.LRC_RED,
            artist = hit.optStr("artist"),
        )
    }

    private fun JSONObject.lrcRedDurationMs(): Long? =
        optDouble("duration", 0.0).takeIf { it > 0.0 }?.times(1_000.0)?.toLong()

    private fun kugouDownload(candidate: JSONObject, format: String, headers: Map<String, String>): String? {
        val url = "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=$format&charset=utf8" +
            "&id=${candidate.optStr("id")?.metaEncoded()}&accesskey=${candidate.optStr("accesskey")?.metaEncoded()}"
        return http.getJson(url, headers, LYRIC_CALL_TIMEOUT_MS)?.optStr("content")
    }

    private fun getGenius(artist: String, track: String, ua: String): LyricsCandidate? {
        if (track.isBlank()) return null
        val headers = mapOf("User-Agent" to ua, "Accept-Language" to "en-US,en;q=0.9")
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
        if (song.optBoolean("instrumental", false)) {
            return LyricsCandidate("instrumental", title, null, Provider.GENIUS, songArtist)
        }
        val html = http.getText(song.optStr("url") ?: return null, headers + ("Accept" to "text/html"), LYRIC_CALL_TIMEOUT_MS)
            ?: return null
        val lyric = extractGeniusLyrics(html) ?: return null
        return LyricsCandidate(lyric.cleanLyricsText(), title, null, Provider.GENIUS, songArtist)
    }

    private suspend fun getMusixmatch(artist: String, track: String, ua: String, isrc: String?): LyricsCandidate? {
        if (track.isBlank()) return null
        val token = musixmatch.token(ua) ?: return null
        val (candidate, unauthorized) = musixmatchAttempt(artist, track, ua, token, isrc)
        if (candidate != null || !unauthorized) return candidate
        // Expired/blocked token — invalidate and retry once with a fresh one.
        musixmatch.invalidate()
        val fresh = musixmatch.token(ua, forceRefresh = true) ?: return null
        return musixmatchAttempt(artist, track, ua, fresh, isrc).first
    }

    /** Returns candidate + whether the body-level status was 401 (expired/blocked token). */
    private fun musixmatchAttempt(
        artist: String,
        track: String,
        ua: String,
        token: String,
        isrc: String?,
    ): Pair<LyricsCandidate?, Boolean> {
        val url = "https://apic-desktop.musixmatch.com/ws/1.1/macro.subtitles.get" +
            "?format=json&namespace=lyrics_richsynched&subtitle_format=lrc&app_id=web-desktop-app-v1.0" +
            "&q_artist=${artist.metaEncoded()}&q_track=${track.metaEncoded()}" +
            isrc?.let { "&track_isrc=$it" }.orEmpty() +
            "&usertoken=$token"
        val json = http.getJson(url, musixmatch.headers(ua), LYRIC_CALL_TIMEOUT_MS) ?: return null to false
        val status = json.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code", 0)
        if (status == 401) return null to true
        if (status != 200) return null to false
        val macro = json.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONObject("macro_calls") ?: return null to false

        val trackObj = macro.optJSONObject("matcher.track.get")
            ?.optJSONObject("message")?.optJSONObject("body")?.optJSONObject("track")
        val durationMs = trackObj?.optLong("track_length", 0L)?.takeIf { it > 0L }?.times(1_000L)
        val matchedTitle = trackObj?.optStr("track_name") ?: track
        val matchedArtist = trackObj?.optStr("artist_name")
        if (trackObj?.optInt("instrumental", 0) == 1) {
            return LyricsCandidate("instrumental", matchedTitle, durationMs, Provider.MUSIXMATCH, matchedArtist) to false
        }
        val synced = macro.optJSONObject("track.subtitles.get")
            ?.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONArray("subtitle_list")?.optJSONObject(0)
            ?.optJSONObject("subtitle")?.optStr("subtitle_body")
        val plain = macro.optJSONObject("track.lyrics.get")
            ?.optJSONObject("message")?.optJSONObject("body")
            ?.optJSONObject("lyrics")?.optStr("lyrics_body")
        val raw = synced ?: plain ?: return null to false
        return LyricsCandidate(raw.cleanLyricsText(), matchedTitle, durationMs, Provider.MUSIXMATCH, matchedArtist) to false
    }

    private enum class Provider(val label: String, val option: MetadataEnricherOption) {
        LRCLIB("LRCLIB", MetadataEnricherOption.LYRICS_LRCLIB),
        VOCADB("VocaDB", MetadataEnricherOption.LYRICS_VOCADB),
        NETEASE("NetEase", MetadataEnricherOption.LYRICS_NETEASE),
        QQ("QQ Music", MetadataEnricherOption.LYRICS_QQ),
        MUSIXMATCH("Musixmatch", MetadataEnricherOption.LYRICS_MUSIXMATCH),
        KUGOU("Kugou", MetadataEnricherOption.LYRICS_KUGOU),
        GENIUS("Genius", MetadataEnricherOption.LYRICS_GENIUS),
        LRC_RED("lrc.red", MetadataEnricherOption.LYRICS_LRC_RED),
        BETTER_LYRICS("BetterLyrics", MetadataEnricherOption.LYRICS_BETTER_LYRICS),
        LYRICS_PLUS("LyricsPlus", MetadataEnricherOption.LYRICS_LYRICS_PLUS),
        APPLE_MUSIC("Apple Music", MetadataEnricherOption.LYRICS_APPLE_MUSIC),
    }

    private data class ProviderSearch(
        val provider: Provider,
        val shortened: Boolean,
        val work: Deferred<LyricsCandidate?>,
        val result: Deferred<LyricsCandidate?>,
    )

    private data class LyricsCandidate(
        val lyrics: String,
        val title: String?,
        val durationMs: Long?,
        val provider: Provider,
        val artist: String? = null,
    ) {
        fun adjusted(
            playbackDurationMs: Long?,
            referenceDurationMs: Long?,
            requestedTitle: String,
            uncertain: Boolean,
        ): String {
            val effectiveReference = durationMs
                ?: playbackDurationMs?.takeIf { isSpeedVariant(title.orEmpty()) }
                ?: referenceDurationMs
            return adjustOnlineLyrics(
                lyrics = lyrics,
                playbackDurationMs = playbackDurationMs,
                referenceDurationMs = effectiveReference,
                fetchedTitle = title,
                uncertainNormalTitleDelay = uncertain && isSpeedVariant(requestedTitle),
            )
        }

        fun score(
            requestedTitle: String,
            playbackDurationMs: Long?,
            normalDurationMs: Long?,
            consensusDurationMs: Long?,
            consensusLyricEndMs: Long?,
        ): Double {
            var score = metaSimilarity(requestedTitle, title.orEmpty()) * 100.0
            if (lastLyricsTimestampMs(lyrics) != null) score += 25.0
            if (WORD_STAMP.containsMatchIn(lyrics)) score += WORD_SYNC_BONUS
            score += when (provider) {
                Provider.APPLE_MUSIC -> 5.5
                Provider.LRCLIB -> 5.0
                Provider.BETTER_LYRICS -> 4.8
                Provider.LRC_RED -> 4.5
                Provider.LYRICS_PLUS -> 4.2
                Provider.MUSIXMATCH -> 4.0
                Provider.KUGOU -> 3.5
                Provider.NETEASE -> 3.0
                Provider.QQ -> 2.0
                Provider.VOCADB -> 1.0
                Provider.GENIUS -> 0.5
            }
            durationMs?.let { duration ->
                if (playbackDurationMs != null && abs(duration - playbackDurationMs) <= DURATION_TOLERANCE_MS) {
                    score += 120.0
                } else if (normalDurationMs != null) {
                    score += (40.0 - abs(duration - normalDurationMs) / 1_000.0).coerceAtLeast(0.0)
                } else if (consensusDurationMs != null) {
                    score += (25.0 - abs(duration - consensusDurationMs) / 1_000.0).coerceAtLeast(0.0)
                }
            } ?: run {
                val lyricEnd = lastLyricsTimestampMs(lyrics)
                if (lyricEnd != null && consensusLyricEndMs != null) {
                    score += (20.0 - abs(lyricEnd - consensusLyricEndMs) / 1_000.0).coerceAtLeast(0.0)
                }
            }
            return score
        }
    }
}

data class FetchedLyrics(
    val lyrics: String?,
    val providers: List<String>,
    val attempts: List<com.tanos.inami.model.LyricsSourceAttempt> = emptyList(),
)

/** Candidates below this title similarity are rejected unless the request is a speed variant. */
private const val MIN_LYRICS_SIMILARITY = 0.5

private const val WORD_SYNC_BONUS = 6.0

private const val TIER_SYNCED = 0
private const val TIER_UNSYNCED = 1
private const val TIER_OVERRUNNING = 2
private val WORD_STAMP = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

/** Per-HTTP-call timeout for lyric providers (OkHttp watchdog aborts hung blocking calls). */
private const val LYRIC_CALL_TIMEOUT_MS = 10_000L

/** Hard cap per provider attempt so one slow host can't stall the whole race. */
private const val PROVIDER_TIMEOUT_MS = 15_000L

/** QQ returns this text as the "lyric" of instrumental tracks. */
private const val QQ_INSTRUMENTAL_MARKER = "此歌曲为没有填词的纯音乐，请您欣赏"

private const val LRC_RED_HIT_LIMIT = 10
private const val LRC_RED_DURATION_WINDOW_MS = 20_000.0

private const val RECORDING_WAIT_MS = 4_000L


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
