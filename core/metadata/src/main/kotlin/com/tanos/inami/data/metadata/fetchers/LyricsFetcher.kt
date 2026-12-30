package com.tanos.inami.data.metadata.fetchers

import com.tanos.inami.model.LyricsSourceAttempt
import com.tanos.inami.model.LyricsSourceState
import com.tanos.inami.common.InamiConstants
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
import kotlinx.coroutines.delay
import com.tanos.inami.data.SourceHealthGate
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.SourceOutcome
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import com.tanos.inami.data.metadata.optStr
import kotlin.math.abs
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.isInstrumentalPlaceholderLyrics
import com.tanos.inami.data.metadata.sources.LyricsRecording
import com.tanos.inami.data.metadata.sources.LyricsRequest
import com.tanos.inami.data.metadata.sources.LyricsSource

data class OnlineLyricsResult(
    val lyrics: String,
    val normalTrackDurationMs: Long? = null,
    val attempts: List<LyricsSourceAttempt> = emptyList(),
)

/**
 * Races every enabled lyrics source and keeps the best fit. LRCLIB and VocaDB are built in; the full build's
 * provider modules add the rest as [LyricsSource]s.
 */
class LyricsFetcher(
    private val http: MetadataHttp,
    sources: List<LyricsSource> = emptyList(),
    private val health: SourceHealthGate = SourceHealthGate.None,
) {
    private val recordingIdentifier = RecordingIdentifier(http)

    private val lrclib = Provider("LRCLIB", MetadataEnricherOption.LYRICS_LRCLIB, rank = 5.0) { artist, track, ua, _, _ ->
        getLrcLib(artist, track, ua)
    }
    private val vocadb = Provider("VocaDB", MetadataEnricherOption.LYRICS_VOCADB, rank = 1.0) { artist, track, ua, _, _ ->
        getVocaDb(artist, track, ua)
    }
    private val allProviders: List<Provider> = listOf(lrclib, vocadb) + (listOf(UnisonLyrics) + sources).map { source ->
        Provider(source.label, source.option, source.rank) { artist, track, ua, playbackDurationMs, recording ->
            val request = LyricsRequest(artist, track, playbackDurationMs, ua) {
                recording()?.let { LyricsRecording(it.isrc, it.title, it.artist, it.durationMs) }
            }
            source.find(request, http)?.let { found ->
                LyricsCandidate(found.lyrics, found.title, found.durationMs, this, found.artist)
            }
        }
    }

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
        settleAfterMs: Long? = null,
        onAttempts: (List<LyricsSourceAttempt>) -> Unit = {},
    ): FetchedLyrics = coroutineScope {
        if (artist.isBlank() && track.isBlank()) return@coroutineScope FetchedLyrics(null, emptyList())
        val ua = InamiConstants.USER_AGENT
        val readings = LyricsReadings.of(artist, track)
        val enabled = allProviders.filter { enabledOptions == null || it.option in enabledOptions }
        val providers = enabled.filter { health.status(HEALTH_AREA, it.label) != SourceHealthStatus.OFF }.ifEmpty { enabled }
        val outcomes = LinkedHashMap<String, SourceOutcome>()
        val answered = AtomicBoolean(false)
        val searches = mutableListOf<ProviderSearch>()
        val completedCandidates = mutableListOf<LyricsCandidate>()
        var bestDeliveredScore = Double.NEGATIVE_INFINITY
        var delivered: Provider? = null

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

        fun namesAgree(candidate: LyricsCandidate): Boolean {
            val reading = candidate.reading ?: readings.first()
            val similarity = metaSimilarity(reading.track, candidate.title.orEmpty())
            if (reading.guessed) {
                return similarity >= MIN_GUESSED_SIMILARITY && !candidate.artist.isNullOrBlank() &&
                    LyricsMatchGate.artistAgrees(reading.artist, candidate.artist)
            }
            return (requestIsVariant || similarity >= MIN_LYRICS_SIMILARITY) &&
                LyricsMatchGate.artistAgrees(artist, candidate.artist)
        }

        fun accept(candidate: LyricsCandidate): Boolean =
            !com.tanos.inami.model.isRawLyricsPayload(candidate.lyrics) &&
                namesAgree(candidate) &&
                LyricsMatchGate.numbersAgree(candidate.reading?.track ?: track, candidate.title) &&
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

        fun launch(provider: Provider, readingIndex: Int, headStartMs: Long = 0L) {
            val reading = readings[readingIndex]
            val requested = AtomicBoolean(headStartMs == 0L)
            // Split work/waiter: search() is blocking OkHttp I/O, so the waiter enforces a hard
            // per-provider deadline the select loop can observe even if the call hangs (the
            // per-call OkHttp timeout then reaps the abandoned request).
            val work = async(Dispatchers.IO) {
                if (headStartMs > 0L) {
                    delay(headStartMs)
                    if (answered.get()) return@async SearchAttempt(null, skipped = true)
                    requested.set(true)
                }
                http.abortOnCancel {
                    val checkpoint = http.checkpoint()
                    runCatching {
                        search(provider, reading, ua, playbackDurationMs, if (readingIndex == 0) recording else unidentified)
                    }.fold(
                        onSuccess = { found ->
                            // A request the local rate limiter or the host itself refused never answered, so it is no
                            // evidence this source has no lyrics: it counts as a failure, never as an empty answer.
                            val refused = found == null && http.failuresSince(checkpoint).any {
                                it.kind == MetadataHttpFailureKind.OVERLOADED || it.kind == MetadataHttpFailureKind.CANCELLED
                            }
                            SearchAttempt(found, failed = refused)
                        },
                        onFailure = { SearchAttempt(null, failed = true) },
                    )
                }
            }
            searches += ProviderSearch(
                provider = provider,
                readingIndex = readingIndex,
                requested = requested,
                work = work,
                result = async {
                    withTimeoutOrNull(PROVIDER_TIMEOUT_MS + headStartMs) { work.await() }
                        ?: run {
                            if (!work.isCompleted) http.markInconclusive()
                            work.cancel()
                            SearchAttempt(null, failed = true)
                        }
                },
            )
        }

        // Sources that keep coming back empty for this user start late and are skipped once others answered.
        providers.forEach { provider ->
            val slowed = health.status(HEALTH_AREA, provider.label) == SourceHealthStatus.SLOWED
            launch(provider, readingIndex = 0, headStartMs = if (slowed) SLOWED_HEAD_START_MS else 0L)
        }

        // One entry per enabled source: how well its best title fits, and whether its lyrics are the ones in use.
        fun sourceAttempts(used: Provider?, running: Boolean) = providers.map { provider ->
            val accuracy = completedCandidates.filter { it.provider == provider }
                .maxOfOrNull { (metaSimilarity(it.reading?.track ?: track, it.title.orEmpty()) * 100).toInt() }
            LyricsSourceAttempt(
                source = provider.label,
                matched = accuracy != null && provider == used,
                accuracyPercent = accuracy ?: 0,
                state = when {
                    running && searches.any { it.provider == provider } -> LyricsSourceState.CHECKING
                    accuracy != null -> LyricsSourceState.CHECKED
                    outcomes[provider.label] == SourceOutcome.FAILED -> LyricsSourceState.NO_ANSWER
                    outcomes[provider.label] == null -> LyricsSourceState.SKIPPED
                    else -> LyricsSourceState.CHECKED
                },
            )
        }
        onAttempts(sourceAttempts(used = null, running = true))

        // With [settleAfterMs], the first fitting synced lyrics give the others that long to beat them instead of
        // waiting out every provider's timeout; a batch enrich doesn't need the last provider's answer.
        var settleDeadline: Long? = null
        try {
            while (searches.isNotEmpty()) {
                val remaining = settleDeadline?.let { it - System.nanoTime() / 1_000_000L }
                if (remaining != null && remaining <= 0L) break
                val settled = withTimeoutOrNull(remaining ?: Long.MAX_VALUE) {
                    select<Pair<ProviderSearch, SearchAttempt>> {
                        searches.forEach { search ->
                            search.result.onAwait { search to it }
                        }
                    }
                } ?: break
                val (completed, attempt) = settled
                val candidate = attempt.candidate
                val accepted = candidate != null && accept(candidate)
                searches.remove(completed)
                if (!attempt.skipped) {
                    val outcome = when {
                        accepted -> SourceOutcome.USEFUL
                        attempt.failed -> SourceOutcome.FAILED
                        else -> SourceOutcome.EMPTY
                    }
                    val label = completed.provider.label
                    if (completed.readingIndex == 0 || outcome == SourceOutcome.USEFUL) {
                        if (outcomes[label] != SourceOutcome.USEFUL) outcomes[label] = outcome
                    }
                }
                if (candidate != null) {
                    completedCandidates += candidate
                    // Progressive delivery: whenever a fitting synced candidate beats everything
                    // delivered so far, overwrite the lyrics immediately — a slower provider
                    // with a better match wins mid-race instead of only at the end. Unsynced and
                    // overrunning lyrics are held back: a synced match may still arrive.
                    if (accepted && tier(candidate) == TIER_SYNCED) {
                        val score = candidate.score(
                            requestedTitle = candidate.reading?.track ?: track,
                            playbackDurationMs = playbackDurationMs,
                            normalDurationMs = normalTrackDurationMs,
                            consensusDurationMs = consensusDurationMs(),
                            consensusLyricEndMs = consensusLyricEndMs(),
                        )
                        if (score > bestDeliveredScore) {
                            bestDeliveredScore = score
                            delivered = candidate.provider
                            answered.set(true)
                            onLyricsUpdate(candidate.adjusted(playbackDurationMs, normalTrackDurationMs, track, false))
                        }
                        if (settleAfterMs != null && settleDeadline == null) {
                            settleDeadline = System.nanoTime() / 1_000_000L + settleAfterMs
                        }
                    }
                }

                // Each provider moves on to its next reading as soon as ITS OWN last one settles. LRCLIB also
                // retries the shortened artist after a hit, which can outscore the full one. A source that did
                // not answer at all is left alone, and guesses stop once anything fitting was delivered.
                val next = readings.getOrNull(completed.readingIndex + 1)
                if (next != null && !attempt.skipped && !attempt.failed &&
                    (!accepted || (completed.provider === lrclib && next.track == track)) &&
                    !(next.guessed && answered.get())
                ) {
                    launch(completed.provider, completed.readingIndex + 1)
                }
                if (answered.get()) {
                    searches.removeAll { waiting ->
                        (!waiting.requested.get()).also { idle ->
                            if (idle) {
                                waiting.result.cancel()
                                waiting.work.cancel()
                            }
                        }
                    }
                }
                onAttempts(sourceAttempts(delivered, running = true))
            }
            health.reportRace(HEALTH_AREA, outcomes)
            val consensusDuration = consensusDurationMs()
            val consensusLyricEnd = consensusLyricEndMs()
            // Gate BEFORE the synced-preference fallback, otherwise ifEmpty would re-admit
            // the rejected low-similarity candidates.
            val selectableCandidates = completedCandidates.filter(::accept).groupBy(::tier).minByOrNull { it.key }?.value.orEmpty()
            val best = selectableCandidates.maxByOrNull { candidate ->
                candidate.score(
                    requestedTitle = candidate.reading?.track ?: track,
                    playbackDurationMs = playbackDurationMs,
                    normalDurationMs = normalTrackDurationMs,
                    consensusDurationMs = consensusDuration,
                    consensusLyricEndMs = consensusLyricEnd,
                )
            }
            val attempts = sourceAttempts(best?.provider, running = false)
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
        reading: LyricsReading,
        ua: String,
        playbackDurationMs: Long?,
        recording: suspend () -> Recording?,
    ): LyricsCandidate? =
        provider.find(provider, reading.artist, reading.track, ua, playbackDurationMs, recording)?.let { candidate ->
            // Any provider (or one relaying another) can answer an instrumental with a stand-in line.
            val lyrics = if (isInstrumentalPlaceholderLyrics(candidate.lyrics)) "instrumental" else candidate.lyrics
            candidate.copy(lyrics = lyrics, reading = reading)
        }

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
                provider = lrclib,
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
                provider = lrclib,
                artist = foundArtist,
            )
        }
        val raw = synced ?: plain ?: return null
        return LyricsCandidate(
            lyrics = raw.cleanLyricsText(),
            title = json.optStr("trackName") ?: track,
            durationMs = json.optLong("duration").takeIf { it > 0 }?.times(1_000L),
            provider = lrclib,
            artist = foundArtist,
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
            provider = vocadb,
            artist = matchedArtist,
        )
    }

    private class Provider(
        val label: String,
        val option: MetadataEnricherOption,
        val rank: Double,
        val find: suspend Provider.(
            artist: String,
            track: String,
            ua: String,
            playbackDurationMs: Long?,
            recording: suspend () -> Recording?,
        ) -> LyricsCandidate?,
    )

    private class ProviderSearch(
        val provider: Provider,
        val readingIndex: Int,
        val requested: AtomicBoolean,
        val work: Deferred<SearchAttempt>,
        val result: Deferred<SearchAttempt>,
    )

    private class SearchAttempt(
        val candidate: LyricsCandidate?,
        val failed: Boolean = false,
        val skipped: Boolean = false,
    )

    private data class LyricsCandidate(
        val lyrics: String,
        val title: String?,
        val durationMs: Long?,
        val provider: Provider,
        val artist: String? = null,
        val reading: LyricsReading? = null,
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
            score += provider.rank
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
    val attempts: List<LyricsSourceAttempt> = emptyList(),
)

/** Candidates below this title similarity are rejected unless the request is a speed variant. */
private const val MIN_LYRICS_SIMILARITY = 0.5

/** An artist and title guessed from an upload's name must match almost exactly. */
private const val MIN_GUESSED_SIMILARITY = 0.8

private const val WORD_SYNC_BONUS = 6.0

private const val TIER_SYNCED = 0
private const val TIER_UNSYNCED = 1
private const val TIER_OVERRUNNING = 2
private val WORD_STAMP = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

/** Per-HTTP-call timeout for lyric providers (OkHttp watchdog aborts hung blocking calls). */
private const val LYRIC_CALL_TIMEOUT_MS = 10_000L

/** Hard cap per provider attempt so one slow host can't stall the whole race. */
private const val PROVIDER_TIMEOUT_MS = 15_000L

private const val HEALTH_AREA = "lyrics"

private const val SLOWED_HEAD_START_MS = 1_500L

private const val RECORDING_WAIT_MS = 4_000L
