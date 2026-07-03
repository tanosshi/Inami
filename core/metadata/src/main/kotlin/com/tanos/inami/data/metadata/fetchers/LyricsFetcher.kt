package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.data.metadata.DURATION_TOLERANCE_MS
import com.tanos.inami.data.metadata.adjustOnlineLyrics
import com.tanos.inami.data.metadata.cleanLyricsText
import com.tanos.inami.data.metadata.isSpeedVariant
import com.tanos.inami.data.metadata.lastLyricsTimestampMs
import com.tanos.inami.data.metadata.metaSimilarity
import com.tanos.inami.data.metadata.metaEncoded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import com.tanos.inami.model.MetadataEnricherOption

data class OnlineLyricsResult(
    val lyrics: String,
    val normalTrackDurationMs: Long? = null,
    val attempts: List<com.tanos.inami.model.LyricsSourceAttempt> = emptyList(),
)

class LyricsFetcher(private val http: MetadataHttp) {

    suspend fun fetch(
        artist: String,
        track: String,
        playbackDurationMs: Long? = null,
        normalTrackDurationMs: Long? = null,
        onFirstResult: suspend (String) -> Unit = {},
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): String? = fetchDetailed(
        artist = artist,
        track = track,
        playbackDurationMs = playbackDurationMs,
        normalTrackDurationMs = normalTrackDurationMs,
        onFirstResult = onFirstResult,
        enabledOptions = enabledOptions,
    ).lyrics

    suspend fun fetchDetailed(
        artist: String,
        track: String,
        playbackDurationMs: Long? = null,
        normalTrackDurationMs: Long? = null,
        onFirstResult: suspend (String) -> Unit = {},
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): FetchedLyrics = coroutineScope {
        if (artist.isBlank() && track.isBlank()) return@coroutineScope FetchedLyrics(null, emptyList())
        val ua = randomBrowserUserAgent()
        val shortenedArtist = artist.substringBefore(',').trim()
            .takeIf { it.isNotBlank() && it != artist.trim() }
        val providers = Provider.entries.filter { enabledOptions == null || it.option in enabledOptions }
        val otherProviders = providers.filterNot { it == Provider.LRCLIB }
        val searches = mutableListOf<ProviderSearch>()
        val completedCandidates = mutableListOf<LyricsCandidate>()
        var firstDelivered = false
        var failedFullNameOthers = 0
        var shortenedOthersStarted = false

        fun launch(provider: Provider, searchArtist: String, shortened: Boolean) {
            searches += ProviderSearch(
                provider = provider,
                shortened = shortened,
                result = async(Dispatchers.IO) {
                    runCatching { search(provider, searchArtist, track, ua) }.getOrNull()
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
                    if (!firstDelivered) {
                        firstDelivered = true
                        onFirstResult(candidate.adjusted(playbackDurationMs, normalTrackDurationMs, track, false))
                    }
                }

                if (shortenedArtist != null && !completed.shortened) {
                    if (completed.provider == Provider.LRCLIB) {
                        launch(Provider.LRCLIB, shortenedArtist, shortened = true)
                    } else {
                        failedFullNameOthers++
                        if (failedFullNameOthers == otherProviders.size && !shortenedOthersStarted) {
                            shortenedOthersStarted = true
                            otherProviders.forEach { launch(it, shortenedArtist, shortened = true) }
                        }
                    }
                }
            }
            val durations = completedCandidates.mapNotNull { it.durationMs }.sorted()
            val consensusDuration = durations.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }
            val lyricEnds = completedCandidates.mapNotNull { lastLyricsTimestampMs(it.lyrics) }.sorted()
            val consensusLyricEnd = lyricEnds.takeIf { it.isNotEmpty() }?.let { it[it.size / 2] }
            val selectableCandidates = completedCandidates
                .filter { lastLyricsTimestampMs(it.lyrics) != null }
                .ifEmpty { completedCandidates }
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
            searches.forEach { it.result.cancel() }
        }
    }

    private fun search(provider: Provider, artist: String, track: String, ua: String): LyricsCandidate? =
        when (provider) {
            Provider.LRCLIB -> getLrcLib(artist, track, ua)
            Provider.VOCADB -> getVocaDb(artist, track, ua)
            Provider.NETEASE -> getNetease(artist, track, ua)
        }

    private fun getLrcLib(artist: String, track: String, ua: String): LyricsCandidate? {
        if (artist.isBlank() || track.isBlank()) return null
        val url = "https://lrclib.net/api/get?artist_name=${artist.metaEncoded()}&track_name=${track.metaEncoded()}"
        val json = http.getJson(url, mapOf("User-Agent" to ua)) ?: return null
        if (json.optInt("statusCode", 0) == 404) return null
        if (json.optBoolean("instrumental", false)) {
            return LyricsCandidate(
                lyrics = "instrumental",
                title = json.optStr("trackName"),
                durationMs = json.optLong("duration").takeIf { it > 0 }?.times(1_000L),
                provider = Provider.LRCLIB,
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
            )
        }
        val raw = synced ?: plain ?: return null
        return LyricsCandidate(
            lyrics = raw.cleanLyricsText(),
            title = json.optStr("trackName") ?: track,
            durationMs = json.optLong("duration").takeIf { it > 0 }?.times(1_000L),
            provider = Provider.LRCLIB,
        )
    }

    private fun getNetease(artist: String, track: String, ua: String): LyricsCandidate? {
        val query = "$artist $track".trim()
        if (query.isBlank()) return null
        val headers = mapOf("Referer" to "https://music.163.com/", "User-Agent" to ua)
        val searchUrl = "https://music.163.com/api/search/get?s=${query.metaEncoded()}&type=1&limit=1&offset=0"
        val searchData = http.getJson(searchUrl, headers) ?: return null
        val song = searchData.optJSONObject("result")?.optJSONArray("songs")?.optJSONObject(0) ?: return null
        val id = song.optLong("id", 0L).takeIf { it != 0L } ?: return null
        val lyricUrl = "https://music.163.com/api/song/lyric?id=$id&lv=1&tv=1"
        val lyricData = http.getJson(lyricUrl, headers) ?: return null
        val lyric = lyricData.optJSONObject("lrc")?.optStr("lyric") ?: return null
        val hasTimestamp = listOf("[00:", "[01:", "[02:", "[03:", "[04:").any { lyric.contains(it) }
        if (!hasTimestamp && lyric.isBlank()) return null
        return LyricsCandidate(
            lyrics = lyric.cleanLyricsText(),
            title = song.optStr("name") ?: track,
            durationMs = song.optLong("duration", 0L).takeIf { it > 0L },
            provider = Provider.NETEASE,
        )
    }

    private fun getVocaDb(artist: String, track: String, ua: String): LyricsCandidate? {
        if (artist.isBlank() || track.isBlank()) return null
        val artistUrl = "https://vocadb.net/api/artists?query=${artist.metaEncoded()}&allowBaseVoicebanks=true&maxResults=10&preferAccurateMatches=false"
        val artistJson = http.getJson(artistUrl, mapOf("User-Agent" to ua)) ?: return null
        val artistItems = artistJson.optJSONArray("items") ?: return null
        val artistIds = mutableListOf<Int>()
        for (i in 0 until artistItems.length()) {
            val item = artistItems.optJSONObject(i) ?: continue
            val id = item.optInt("id", -1)
            if (id != -1) {
                artistIds.add(id)
            }
        }
        if (artistIds.isEmpty()) return null

        var songId = -1
        var matchedTitle: String? = null
        for (id in artistIds) {
            val songUrl = "https://vocadb.net/api/songs?query=${track.metaEncoded()}&start=0&maxResults=10&artistId%5B%5D=$id"
            val songJson = http.getJson(songUrl, mapOf("User-Agent" to ua)) ?: continue
            val songItems = songJson.optJSONArray("items") ?: continue
            if (songItems.length() > 0) {
                val songItem = songItems.optJSONObject(0) ?: continue
                songId = songItem.optInt("id", -1)
                matchedTitle = songItem.optStr("name")
                if (songId != -1) break
            }
        }
        if (songId == -1) return null

        val lyricsUrl = "https://vocadb.net/api/songs/$songId?fields=Lyrics"
        val lyricsJson = http.getJson(lyricsUrl, mapOf("User-Agent" to ua)) ?: return null
        val lyricsArray = lyricsJson.optJSONArray("lyrics") ?: return null
        if (lyricsArray.length() == 0) return null

        val lyricsList = mutableListOf<JSONObject>()
        for (i in 0 until lyricsArray.length()) {
            val item = lyricsArray.optJSONObject(i) ?: continue
            lyricsList.add(item)
        }

        val parts = mutableListOf<JSONObject>()
        val original = lyricsList.firstOrNull {
            it.optString("translationType").equals("Original", ignoreCase = true)
        }
        original?.let { parts.add(it) }

        val romanized = lyricsList.firstOrNull {
            it.optString("translationType").contains("Romanized", ignoreCase = true)
        }
        romanized?.let { parts.add(it) }

        val translations = lyricsList.filter {
            it.optString("translationType").contains("Translation", ignoreCase = true)
        }
        parts.addAll(translations)

        if (parts.isEmpty()) return null

        val lyrics = parts.mapNotNull { item ->
            val transType = item.optString("translationType", "Lyrics")
            val valText = item.optString("value")
            if (valText.isBlank()) return@mapNotNull null

            val cultureCodesArray = item.optJSONArray("cultureCodes")
            val cultureCodes = mutableListOf<String>()
            if (cultureCodesArray != null) {
                for (j in 0 until cultureCodesArray.length()) {
                    val code = cultureCodesArray.optString(j)
                    if (!code.isNullOrBlank()) {
                        cultureCodes.add(code)
                    }
                }
            }
            val cultureStr = if (cultureCodes.isNotEmpty()) " (${cultureCodes.joinToString(", ")})" else ""
            "=== $transType$cultureStr ===\n${valText.cleanLyricsText()}"
        }.joinToString("\n\n\n")
        return LyricsCandidate(
            lyrics = lyrics,
            title = matchedTitle ?: track,
            durationMs = lyricsJson.optLong("lengthSeconds", 0L).takeIf { it > 0L }?.times(1_000L),
            provider = Provider.VOCADB,
        )
    }

    private enum class Provider(val label: String, val option: MetadataEnricherOption) {
        LRCLIB("LRCLIB", MetadataEnricherOption.LYRICS_LRCLIB),
        VOCADB("VocaDB", MetadataEnricherOption.LYRICS_VOCADB),
        NETEASE("NetEase", MetadataEnricherOption.LYRICS_NETEASE),
    }

    private data class ProviderSearch(
        val provider: Provider,
        val shortened: Boolean,
        val result: Deferred<LyricsCandidate?>,
    )

    private data class LyricsCandidate(
        val lyrics: String,
        val title: String?,
        val durationMs: Long?,
        val provider: Provider,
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
            score += when (provider) {
                Provider.LRCLIB -> 5.0
                Provider.NETEASE -> 3.0
                Provider.VOCADB -> 1.0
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
