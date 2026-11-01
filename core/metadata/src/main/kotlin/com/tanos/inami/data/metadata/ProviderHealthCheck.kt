package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.sources.MetadataExtensions
import com.tanos.inami.data.metadata.fetchers.AlbumFromTrackFetcher
import com.tanos.inami.data.metadata.fetchers.ArtistImageFetcher
import com.tanos.inami.data.metadata.fetchers.ArtistRelationsFetcher
import com.tanos.inami.data.metadata.fetchers.ArtworkFetcher
import com.tanos.inami.data.metadata.fetchers.CommunityCommentsFetcher
import com.tanos.inami.data.metadata.fetchers.CoverArtArchiveFetcher
import com.tanos.inami.data.metadata.fetchers.CustomMetadataProviderFetcher
import com.tanos.inami.data.metadata.fetchers.DeezerCoverFetcher
import com.tanos.inami.data.metadata.fetchers.DiscogsFetcher
import com.tanos.inami.data.metadata.fetchers.GenresFetcher
import com.tanos.inami.data.metadata.fetchers.LyricsFetcher
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.data.metadata.fetchers.MetadataHttpFailure
import com.tanos.inami.data.metadata.fetchers.MetadataHttpFailureKind
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.network.ArtistSearchService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

enum class ProviderTestStatus { WORKING, NO_MATCH, FAILED, NEEDS_SETUP }

data class ProviderTestResult(
    /** [MetadataEnricherOption.name] for built-in providers, `custom:<id>` for custom ones. */
    val key: String,
    val status: ProviderTestStatus,
    val summary: String,
    val details: List<String> = emptyList(),
    val latencyMs: Long = 0L,
)

fun providerTestKey(option: MetadataEnricherOption): String = option.name

fun providerTestKey(provider: CustomMetadataProvider): String = "custom:${provider.id}"

/**
 * Asks every selected provider for a well-known song at once and explains each outcome. Every probe gets its own
 * [MetadataHttp] so failures are attributed to the right provider, and a hard deadline that aborts its requests.
 */
internal class ProviderHealthCheck(
    private val client: OkHttpClient,
    private val musicBrainzRateLimit: suspend () -> Unit,
    private val lastFmApiKey: () -> String,
    private val artistSearchService: ArtistSearchService?,
    private val commentsFetcher: CommunityCommentsFetcher,
    private val customProviderFetcher: CustomMetadataProviderFetcher,
    private val extensions: MetadataExtensions,
) {

    fun run(options: Set<MetadataEnricherOption>, customProviders: List<CustomMetadataProvider>): Flow<ProviderTestResult> =
        channelFlow {
            options.filter { it in extensions.availableOptions }.forEach { option ->
                launch { send(probe(providerTestKey(option)) { http -> test(option, http) }) }
            }
            customProviders.forEach { provider ->
                launch { send(probe(providerTestKey(provider)) { testCustom(provider) }) }
            }
        }

    private suspend fun probe(key: String, block: suspend (MetadataHttp) -> ProbeOutcome): ProviderTestResult =
        coroutineScope {
            val http = MetadataHttp(client)
            val startedNs = System.nanoTime()
            val work = async(Dispatchers.IO) {
                try {
                    block(http)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    ProbeOutcome.Failed("${error.javaClass.simpleName}: ${error.message.orEmpty()}".trimEnd(':', ' '))
                }
            }
            val outcome = try {
                withTimeoutOrNull(PROBE_TIMEOUT_MS) { work.await() }
            } catch (error: CancellationException) {
                http.cancelActiveRequests()
                throw error
            }
            if (outcome == null) {
                http.cancelActiveRequests()
                work.cancel()
            }
            val latencyMs = (System.nanoTime() - startedNs) / 1_000_000L
            classify(key, outcome, http.failuresSince(0L), latencyMs)
        }

    private suspend fun test(option: MetadataEnricherOption, http: MetadataHttp): ProbeOutcome = when (option) {
        MetadataEnricherOption.LYRICS_LRCLIB,
        MetadataEnricherOption.LYRICS_NETEASE,
        MetadataEnricherOption.LYRICS_VOCADB,
        MetadataEnricherOption.LYRICS_QQ,
        MetadataEnricherOption.LYRICS_MUSIXMATCH,
        MetadataEnricherOption.LYRICS_KUGOU,
        MetadataEnricherOption.LYRICS_GENIUS,
        MetadataEnricherOption.LYRICS_LRC_RED,
        MetadataEnricherOption.LYRICS_BETTER_LYRICS,
        MetadataEnricherOption.LYRICS_LYRICS_PLUS,
        MetadataEnricherOption.LYRICS_APPLE_MUSIC,
        -> testLyrics(option, http)

        MetadataEnricherOption.COVERS_ITUNES ->
            ArtworkFetcher(http).fetch(ARTIST, ALBUM, useItunes = true, useBandcamp = false).imageUrl.foundCover()

        MetadataEnricherOption.COVERS_BANDCAMP ->
            ArtworkFetcher(http, extensions.albumCovers).fetch(BANDCAMP_ARTIST, BANDCAMP_ALBUM, useItunes = false, useBandcamp = true)
                .imageUrl.foundCover()

        MetadataEnricherOption.COVERS_DEEZER ->
            DeezerCoverFetcher(http).fetchAlbum(ARTIST, ALBUM)?.imageUrl.foundCover()

        MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE ->
            CoverArtArchiveFetcher(http, musicBrainzRateLimit).fetchAlbum(ARTIST, ALBUM).imageUrl.foundCover()

        MetadataEnricherOption.ARTIST_IMAGES_DEEZER ->
            ArtistImageFetcher(http, artistSearchService)
                .fetch(ARTIST, wikidataId = null, tumblrUrl = null, bandcampUrl = null, useDeezer = true)
                .let { image -> image.imageUrl?.let { ProbeOutcome.Found("Artist photo found") } ?: image.error.missing() }

        MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA -> {
            val wikidataId = ArtistRelationsFetcher(http, musicBrainzRateLimit).fetch(ARTIST).wikidataId
            if (wikidataId == null) {
                ProbeOutcome.Missing("MusicBrainz had no Wikidata link for the test artist")
            } else {
                ArtistImageFetcher(http)
                    .fetch(ARTIST, wikidataId = wikidataId, tumblrUrl = null, bandcampUrl = null, useDeezer = false)
                    .let { image -> image.imageUrl?.let { ProbeOutcome.Found("Artist photo found") } ?: image.error.missing() }
            }
        }

        MetadataEnricherOption.ARTIST_IMAGES_TUMBLR -> {
            val tumblrUrl = ArtistRelationsFetcher(http, musicBrainzRateLimit).fetch(ARTIST).tumblrUrl
            if (tumblrUrl == null) {
                ProbeOutcome.Missing("MusicBrainz had no Tumblr link for the test artist")
            } else {
                ArtistImageFetcher(http)
                    .fetch(ARTIST, wikidataId = null, tumblrUrl = tumblrUrl, bandcampUrl = null, useDeezer = false)
                    .let { image -> image.imageUrl?.let { ProbeOutcome.Found("Tumblr avatar found") } ?: image.error.missing() }
            }
        }

        MetadataEnricherOption.ARTIST_LOGOS_THEAUDIODB ->
            http.getJson("https://www.theaudiodb.com/api/v1/json/123/search.php?s=${ARTIST.metaEncoded()}")
                ?.optJSONArray("artists")?.optJSONObject(0)?.optString("strArtistLogo")
                ?.takeIf { it.startsWith("http") }
                ?.let { ProbeOutcome.Found("Artist logo found") }
                ?: ProbeOutcome.Missing()

        MetadataEnricherOption.ARTIST_LOGOS_WIKIMEDIA ->
            http.getJson(
                "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=${ARTIST.metaEncoded()}&language=en&type=item&limit=1&format=json",
            )
                ?.optJSONArray("search")?.optJSONObject(0)?.optString("id")
                ?.takeIf(String::isNotEmpty)
                ?.let { ProbeOutcome.Found("Artist identified · $it") }
                ?: ProbeOutcome.Missing()

        MetadataEnricherOption.TAGS_ITUNES -> {
            val song = AlbumFromTrackFetcher(http, musicBrainzRateLimit)
                .fetch(ARTIST, TITLE, DURATION_MS, allowItunes = true, allowMusicBrainzFallback = false)
                ?.songResult
            if (song == null) {
                ProbeOutcome.Missing()
            } else {
                ProbeOutcome.Found(
                    listOfNotNull(
                        song.optStr("primaryGenreName")?.let { "Genre $it" },
                        song.optStr("collectionName")?.let { "album $it" },
                        song.optStr("releaseDate")?.take(4)?.let { "released $it" },
                    ).joinToString(" · ").ifBlank { "Track matched" },
                )
            }
        }

        MetadataEnricherOption.TAGS_LAST_FM -> {
            val key = lastFmApiKey().trim()
            if (key.isBlank()) {
                ProbeOutcome.NeedsSetup("Add a Last.fm API key in Settings to use Last.fm tags")
            } else {
                GenresFetcher(http) { key }
                    .fetch(ARTIST, TITLE, itunesGenre = null, useLastFm = true, useItunes = false)
                    .genres.foundTags()
            }
        }

        MetadataEnricherOption.TAGS_MUSICBRAINZ ->
            ArtistRelationsFetcher(http, musicBrainzRateLimit).fetch(ARTIST)
                .let { relations ->
                    relations.mbid?.let { mbid ->
                        val genres = relations.genres.take(3).joinToString(", ").takeIf(String::isNotEmpty)
                        ProbeOutcome.Found(listOfNotNull("Artist identified · ${mbid.take(8)}…", genres?.let { "genres $it" }).joinToString(" · "))
                    }
                }
                ?: ProbeOutcome.Missing()

        MetadataEnricherOption.TAGS_DISCOGS ->
            DiscogsFetcher(http).fetch(ARTIST, TITLE, ALBUM)
                ?.let { release ->
                    ProbeOutcome.Found(
                        listOfNotNull(
                            release.genres.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Styles $it" },
                            release.year?.let { "year $it" },
                        ).joinToString(" · "),
                    )
                }
                ?: ProbeOutcome.Missing()

        MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC,
        MetadataEnricherOption.COMMENTS_SOUNDCLOUD,
        MetadataEnricherOption.COMMENTS_LAST_FM,
        -> {
            val result = commentsFetcher.fetch(ARTIST, TITLE, sourceUrl = null, enabledOptions = setOf(option))
            val attempt = result.attempts.firstOrNull()
            when {
                result.comments.isNotEmpty() -> ProbeOutcome.Found("${result.comments.size} comments")
                attempt == null || attempt.worked -> ProbeOutcome.Missing("Reachable, but the test song had no comments")
                else -> ProbeOutcome.Failed(attempt.detail)
            }
        }
    }

    private suspend fun testLyrics(option: MetadataEnricherOption, http: MetadataHttp): ProbeOutcome {
        val fetched = LyricsFetcher(http, extensions.lyrics).fetchDetailed(
            artist = ARTIST,
            track = TITLE,
            playbackDurationMs = DURATION_MS,
            enabledOptions = setOf(option),
        )
        val lyrics = fetched.lyrics ?: return ProbeOutcome.Missing()
        if (lyrics.equals("instrumental", ignoreCase = true)) return ProbeOutcome.Found("Matched, marked instrumental")
        val lines = lyrics.lineSequence().count(String::isNotBlank)
        val kind = when {
            WORD_STAMP.containsMatchIn(lyrics) -> "Word-synced lyrics"
            lastLyricsTimestampMs(lyrics) != null -> "Synced lyrics"
            else -> "Plain lyrics"
        }
        val accuracy = fetched.attempts.firstOrNull()?.accuracyPercent?.takeIf { it > 0 }?.let { " · $it% title match" }
        return ProbeOutcome.Found("$kind · $lines lines${accuracy.orEmpty()}")
    }

    private fun testCustom(provider: CustomMetadataProvider): ProbeOutcome {
        val result = customProviderFetcher.fetch(
            provider,
            MetadataInput(title = TITLE, artist = ARTIST, album = ALBUM, durationMs = DURATION_MS),
        )
        if (result.error != null) return ProbeOutcome.Failed(result.error)
        if (!result.worked) return ProbeOutcome.Missing("Responded, but the mapped paths returned nothing")
        val values = buildList {
            result.lyrics?.let { add("lyrics") }
            result.artworkUrl?.let { add("cover") }
            result.artistImageUrl?.let { add("artist photo") }
            if (result.genres.isNotEmpty()) add("${result.genres.size} genres")
            if (result.comments.isNotEmpty()) add("${result.comments.size} comments")
            listOf(result.title, result.artist, result.album, result.releaseDate).count { !it.isNullOrBlank() }
                .takeIf { it > 0 }?.let { add("$it tag values") }
        }
        return ProbeOutcome.Found("Returned ${values.joinToString()}".takeIf { values.isNotEmpty() } ?: "Returned data")
    }

    private fun String?.foundCover(): ProbeOutcome =
        if (isNullOrBlank()) ProbeOutcome.Missing() else ProbeOutcome.Found("Cover found")

    private fun List<String>.foundTags(): ProbeOutcome =
        if (isEmpty()) ProbeOutcome.Missing() else ProbeOutcome.Found("$size tags · ${take(3).joinToString(", ")}")

    private fun String?.missing(): ProbeOutcome = ProbeOutcome.Missing(this)

    internal sealed interface ProbeOutcome {
        data class Found(val summary: String) : ProbeOutcome
        data class Missing(val reason: String? = null) : ProbeOutcome
        data class NeedsSetup(val reason: String) : ProbeOutcome
        data class Failed(val reason: String) : ProbeOutcome
    }

    internal companion object {
        const val ARTIST = "Coldplay"
        const val TITLE = "Yellow"
        const val ALBUM = "Parachutes"
        const val DURATION_MS = 266_773L
        const val BANDCAMP_ARTIST = "Carpenter Brut"
        const val BANDCAMP_ALBUM = "Leather Teeth"
        const val PROBE_TIMEOUT_MS = 25_000L
        private val WORD_STAMP = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

        fun classify(
            key: String,
            outcome: ProbeOutcome?,
            failures: List<MetadataHttpFailure>,
            latencyMs: Long,
        ): ProviderTestResult {
            val relevant = failures.filter { it.kind != MetadataHttpFailureKind.CANCELLED || outcome == null }
            val details = relevant.map(::failureLine).distinct()
            val blocking = relevant.firstOrNull { it.statusCode != 404 && it.kind != MetadataHttpFailureKind.CANCELLED }
            return when (outcome) {
                null -> ProviderTestResult(
                    key = key,
                    status = ProviderTestStatus.FAILED,
                    summary = "No answer within ${PROBE_TIMEOUT_MS / 1_000} s",
                    details = details,
                    latencyMs = latencyMs,
                )
                is ProbeOutcome.Found -> ProviderTestResult(key, ProviderTestStatus.WORKING, outcome.summary, details, latencyMs)
                is ProbeOutcome.NeedsSetup -> ProviderTestResult(key, ProviderTestStatus.NEEDS_SETUP, outcome.reason, details, latencyMs)
                is ProbeOutcome.Failed -> ProviderTestResult(key, ProviderTestStatus.FAILED, outcome.reason, details, latencyMs)
                is ProbeOutcome.Missing -> if (blocking != null) {
                    ProviderTestResult(key, ProviderTestStatus.FAILED, describe(blocking), details, latencyMs)
                } else {
                    ProviderTestResult(
                        key = key,
                        status = ProviderTestStatus.NO_MATCH,
                        summary = outcome.reason ?: "Reachable, but nothing matched the test song",
                        details = details,
                        latencyMs = latencyMs,
                    )
                }
            }
        }

        fun describe(failure: MetadataHttpFailure): String {
            val code = failure.statusCode
            return when {
                code == 429 -> "Rate limited (HTTP 429). Wait a minute and test again"
                code == 401 || code == 403 -> "Access refused (HTTP $code). The provider is blocking this request"
                code != null && code >= 500 -> "The provider's server failed (HTTP $code)"
                code != null -> "Unexpected response (HTTP $code)"
                failure.kind == MetadataHttpFailureKind.NETWORK -> when (failure.message) {
                    "SocketTimeoutException", "InterruptedIOException" -> "Timed out waiting for the provider"
                    "UnknownHostException" -> "Couldn't find the server. Check your connection or DNS"
                    "ConnectException", "NoRouteToHostException" -> "Couldn't connect to the server"
                    "SSLHandshakeException", "SSLPeerUnverifiedException", "SSLException" -> "Secure connection failed"
                    else -> "Network error (${failure.message ?: "unknown"})"
                }
                failure.kind == MetadataHttpFailureKind.CANCELLED -> "Request was cancelled"
                else -> "Request failed (${failure.message ?: "unknown error"})"
            }
        }

        private fun failureLine(failure: MetadataHttpFailure): String {
            val host = failure.url.toHttpUrlOrNull()?.host ?: failure.url.substringAfter("://").substringBefore('/')
            val reason = failure.statusCode?.let { "HTTP $it" } ?: failure.message ?: failure.kind.name.lowercase()
            return "$host · $reason"
        }
    }
}
