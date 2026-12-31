package com.tanos.inami.data.metadata

import com.tanos.inami.model.InstalledSources
import com.tanos.inami.model.ArtistImageSource
import com.tanos.inami.model.CoverSource
import com.tanos.inami.model.SourceHealthStatus
import com.tanos.inami.model.EnricherBehavior

import org.json.JSONObject

import com.tanos.inami.common.unescapeHtml
import com.tanos.inami.data.metadata.fetchers.*
import com.tanos.inami.data.metadata.translation.LyricsTranslator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import com.tanos.inami.network.ArtistSearchService
import com.tanos.inami.network.http.HttpClientProvider
import com.tanos.inami.data.metadata.sources.MetadataExtensions
import java.util.concurrent.TimeUnit
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import com.tanos.inami.model.providerCategory
import com.tanos.inami.data.CommentProvider
import com.tanos.inami.data.CommunityCommentsFetchResult
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.model.withSpeedTagsFrom


class MetadataFetcher(
    private val client: OkHttpClient = HttpClientProvider.instrument(
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS),
    ).build(),
    private val musicBrainzRateLimit: suspend () -> Unit = {},
    private val lastFmApiKey: () -> String = { "" },
    private val lastFmScrobblesOnly: () -> Boolean = { false },
    private val artistSearchService: ArtistSearchService? = null,
    private val behavior: () -> EnricherBehavior = { EnricherBehavior() },
    private val extensions: MetadataExtensions = MetadataExtensions.None,
    private val installedSources: () -> InstalledSources? = { null },
    private val telemetry: (String, String) -> Unit = { _, _ -> },
    private val sourceHealth: com.tanos.inami.data.SourceHealthGate = com.tanos.inami.data.SourceHealthGate.None,
) {
    private val http = MetadataHttp(client)
    private val albumFromTrack = AlbumFromTrackFetcher(http, musicBrainzRateLimit)
    private val lyricsFetcher = LyricsFetcher(http, extensions.lyrics, sourceHealth)
    private val lyricsTranslator = LyricsTranslator(http, extensions.translations)
    private val artworkFetcher = ArtworkFetcher(http, extensions.albumCovers)
    private val coverArtArchiveFetcher = CoverArtArchiveFetcher(http, musicBrainzRateLimit)
    private val deezerCovers = DeezerCoverFetcher(http)
    private val coverMisses = MissCache(COVER_MISS_TTL_MS, COVER_MISS_CAPACITY)
    private val discogsFetcher = DiscogsFetcher(http)
    private val genresFetcher = GenresFetcher(http, lastFmApiKey)
    private val listenersFetcher = ListenersFetcher(http, lastFmApiKey, extensions.listeners)
    private val relationsFetcher = ArtistRelationsFetcher(http, musicBrainzRateLimit)
    private val artistImageFetcher = ArtistImageFetcher(http, artistSearchService, extensions.artistPageImages)
    private val commentsFetcher = CommunityCommentsFetcher(
        online = ContributedCommentGateway(extensions.comments),
        lastFm = extensions.pageComments?.let { source -> LastFmCommentGateway { artist, title -> source.songComments(artist, title, http) } },
        health = sourceHealth,
    )
    private val customProviderFetcher = CustomMetadataProviderFetcher(http)
    private val healthCheck = ProviderHealthCheck(
        client = client,
        musicBrainzRateLimit = musicBrainzRateLimit,
        lastFmApiKey = lastFmApiKey,
        lastFmScrobblesOnly = lastFmScrobblesOnly,
        artistSearchService = artistSearchService,
        commentsFetcher = commentsFetcher,
        customProviderFetcher = customProviderFetcher,
        extensions = extensions,
    )

    val availableOptions: Set<MetadataEnricherOption> get() = extensions.availableOptions

    val availableTranslations: Set<TranslationProvider> get() = extensions.availableTranslations

    val optionLabels: Map<MetadataEnricherOption, String> get() = extensions.optionLabels

    private fun usableOptions(): Set<MetadataEnricherOption> =
        installedSources()?.let { extensions.availableOptions intersect it.options } ?: extensions.availableOptions

    private fun usableTranslations(): Set<TranslationProvider> =
        installedSources()?.let { extensions.availableTranslations intersect it.translations } ?: extensions.availableTranslations

    private fun allowed(options: Set<MetadataEnricherOption>): Set<MetadataEnricherOption> =
        options intersect usableOptions()

    private fun allowedOrAll(options: Set<MetadataEnricherOption>?): Set<MetadataEnricherOption> =
        options?.let(::allowed) ?: usableOptions()

    /** Runs [block] so that cancelling it also ends its open requests, and nobody else's. */
    suspend fun <T> abortOnCancel(block: suspend () -> T): T = http.abortOnCancel(block)

    suspend fun testCustomProvider(
        provider: CustomMetadataProvider,
        input: MetadataInput,
    ): CustomProviderResult = withContext(Dispatchers.IO) {
        customProviderFetcher.fetch(provider, input)
    }

    fun testProviders(
        options: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
    ): Flow<ProviderTestResult> = healthCheck.run(options, customProviders)

    suspend fun fetchSongComments(
        artist: String,
        title: String,
        sourceUrl: String? = null,
    ): List<EnrichedComment> =
        withContext(Dispatchers.IO) {
            val result = fetchSongCommentsResult(artist, title, sourceUrl)
            if (!result.completed) throw CommentsFetchException("YouTube, SoundCloud, and Last.fm returned no comments")
            result.comments
        }

    suspend fun fetchSongCommentsResult(
        artist: String,
        title: String,
        sourceUrl: String? = null,
        enabledOptions: Set<MetadataEnricherOption>? = null,
        commentTarget: Int = CommunityCommentsFetcher.COMMENTS_PER_LOAD,
        onProgress: ((CommunityCommentsFetchResult) -> Unit)? = null,
    ): CommunityCommentsFetchResult = withContext(Dispatchers.IO) {
        val enabledOptions = allowedOrAll(enabledOptions)
        commentsFetcher.fetch(artist, title, sourceUrl, enabledOptions, commentTarget, onProgress).also { result ->
            result.attempts.forEach { telemetry("commentsProvider", "${it.service}:${if (it.worked) "hit" else "miss"}") }
            telemetry("commentsLookup", if (result.comments.isNotEmpty()) "found" else "empty")
        }
    }

    fun fetchSongCommentsIncremental(
        artist: String,
        title: String,
        sourceUrl: String? = null,
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): kotlinx.coroutines.flow.Flow<CommunityCommentsFetchResult> = commentsFetcher.fetchIncremental(artist, title, sourceUrl, allowedOrAll(enabledOptions))

    suspend fun fetchMoreComments(
        artist: String,
        title: String,
        sourceUrl: String? = null,
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): CommunityCommentsFetchResult = withContext(Dispatchers.IO) {
        commentsFetcher.loadMore(artist, title, sourceUrl, allowedOrAll(enabledOptions))
    }

    suspend fun fetchArtistComments(name: String): List<EnrichedComment> =
        withContext(Dispatchers.IO) {
            extensions.pageComments?.artistComments(name, http).orEmpty()
        }

    suspend fun translateLyrics(
        lines: List<String>,
        targetLang: String,
        sourceLangHint: String?,
        providers: List<TranslationProvider>,
        track: LyricsTranslator.TrackContext?,
    ): LyricsTranslator.Result? = withContext(Dispatchers.IO) {
        lyricsTranslator.translate(lines, targetLang, sourceLangHint, providers.filter { it in usableTranslations() }, track)
            .also { result ->
                telemetry("translationProvider", result?.provider?.let { "${it.name}:hit" } ?: "none:miss")
                telemetry("translationTarget", targetLang)
            }
    }

    suspend fun romanizeLyrics(texts: List<String>, sourceLang: String): List<String>? = withContext(Dispatchers.IO) {
        if (TranslationProvider.GOOGLE_GTX !in usableTranslations()) return@withContext null
        val readings = try {
            http.abortOnCancel { lyricsTranslator.romanize(texts, sourceLang) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        telemetry("romanization", if (readings == null) "$sourceLang:miss" else "$sourceLang:hit")
        readings
    }

    fun lyricsFitTrack(lyrics: String, durationMs: Long?): Boolean =
        LyricsMatchGate.durationAgrees(durationMs, null, lastLyricsTimestampMs(lyrics))

    suspend fun fetchLyrics(
        artist: String,
        title: String,
        playbackDurationMs: Long? = null,
        knownNormalDurationMs: Long? = null,
        allowItunesDurationLookup: Boolean = false,
        onLyricsUpdate: suspend (String) -> Unit = {},
        enabledOptions: Set<MetadataEnricherOption>? = null,
    ): OnlineLyricsResult? = lookUpLyrics(
        artist, title, playbackDurationMs, knownNormalDurationMs, allowItunesDurationLookup, onLyricsUpdate, enabledOptions,
    ).result

    suspend fun lookUpLyrics(
        artist: String,
        title: String,
        playbackDurationMs: Long? = null,
        knownNormalDurationMs: Long? = null,
        allowItunesDurationLookup: Boolean = false,
        onLyricsUpdate: suspend (String) -> Unit = {},
        enabledOptions: Set<MetadataEnricherOption>? = null,
        onAttempts: (List<com.tanos.inami.model.LyricsSourceAttempt>) -> Unit = {},
    ): LyricsLookup = withContext(Dispatchers.IO) {
        val enabledOptions = allowedOrAll(enabledOptions)
        var attempts = emptyList<com.tanos.inami.model.LyricsSourceAttempt>()
        val outcome = http.withOutcome {
            val cleanTitle = title.cleanTitle()
            val normalDuration = knownNormalDurationMs ?: if (allowItunesDurationLookup && isSpeedVariant(cleanTitle)) {
                fetchNormalTrackDuration(artist.trim(), cleanTitle)
            } else {
                null
            }
            val detailed = lyricsFetcher.fetchDetailed(
                artist = artist.trim(),
                track = cleanTitle,
                playbackDurationMs = playbackDurationMs,
                normalTrackDurationMs = normalDuration,
                onLyricsUpdate = onLyricsUpdate,
                enabledOptions = enabledOptions,
                onAttempts = onAttempts,
            )
            attempts = detailed.attempts
            detailed.lyrics?.let { OnlineLyricsResult(it, normalDuration, detailed.attempts) }
        }
        recordLyricsLookup(outcome.value != null, outcome.conclusive, attempts)
        LyricsLookup(outcome.value, outcome.conclusive, attempts)
    }

    suspend fun fetch(
        input: MetadataInput,
        existing: MetadataResult? = null,
        options: Set<MetadataEnricherOption> = MetadataEnricherOption.entries.toSet(),
        customProviders: List<CustomMetadataProvider> = emptyList(),
        onProgress: (String) -> Unit = {},
    ): MetadataResult = withContext(Dispatchers.IO) {
        val options = allowed(options)
        val httpCheckpoint = http.checkpoint()
        val notes = mutableListOf<String>()
        val sources = mutableListOf<String>()
        var title = input.title.unescapeHtml().cleanTitle()
        val requestedTitle = title
        var artist = input.artist.unescapeHtml().trim()
        var album = input.album.unescapeHtml().trim()
        val useItunes = MetadataEnricherOption.TAGS_ITUNES in options
        val useMusicBrainz = MetadataEnricherOption.TAGS_MUSICBRAINZ in options
        val useCoverArtArchive = MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE in options
        val useDiscogs = MetadataEnricherOption.TAGS_DISCOGS in options
        val fieldHealth = TagFieldHealth(sourceHealth)
        val identityItunes = useItunes && fieldHealth.runs(TagFieldHealth.IDENTITY, TagFieldHealth.ITUNES)
        val identityMusicBrainz = useMusicBrainz && fieldHealth.runs(TagFieldHealth.IDENTITY, TagFieldHealth.MUSICBRAINZ)
        splitTitle(artist)?.let { (embeddedArtist, embeddedTitle) ->
            if (title.isLikelyArtistChannel(embeddedArtist)) {
                artist = embeddedArtist
                title = embeddedTitle.cleanTitle()
                notes += "Recovered artist/title from uploader-shaped metadata."
            }
        }

        onProgress("Identifying track...")
        if (artist.isMetaUnknownArtist() && identityItunes) {
            val split = splitTitle(title)
            if (split != null) {
                val (p0, p1) = split
                if (hasFaultyUnicode(p0) && !hasFaultyUnicode(p1)) {
                    artist = p0
                    title = p1
                    notes += "Split artist/title via faulty-unicode quality gate (p0=artist)."
                } else if (!hasFaultyUnicode(p0) && hasFaultyUnicode(p1)) {
                    artist = p1
                    title = p0
                    notes += "Split artist/title via faulty-unicode quality gate (p1=artist)."
                } else {
                    val tryA = albumFromTrack.fetch(
                        artist = p0,
                        track = p1,
                        expectedDurationMs = input.durationMs,
                        allowMusicBrainzFallback = false,
                    )
                    if (tryA != null && (tryA.colName != null || tryA.songResult != null)) {
                        artist = p0
                        title = p1
                        notes += "Split artist/title resolved by getAlbumFromTrack A."
                    } else {
                        val tryB = albumFromTrack.fetch(
                            artist = p1,
                            track = p0,
                            expectedDurationMs = input.durationMs,
                            allowMusicBrainzFallback = false,
                        )
                        artist = p1
                        title = p0
                        if (tryB != null && (tryB.colName != null || tryB.songResult != null)) {
                            notes += "Split artist/title resolved by getAlbumFromTrack B."
                        } else {
                            notes += "Split artist/title defaulted (p1=artist)."
                        }
                    }
                }
            }
        }

        val mainAlRes: AlbumFromTrack?
        val identityLookup = http.withOutcome {
            val first = if (identityItunes || identityMusicBrainz) {
                albumFromTrack.fetch(
                    artist = artist.ifBlank { " " },
                    track = title,
                    expectedDurationMs = input.durationMs,
                    allowItunes = identityItunes,
                    allowMusicBrainzFallback = identityMusicBrainz,
                )
            } else null
            val swapped = if (first?.songResult != null && first.confidence >= TRUSTED_ITUNES_CONFIDENCE) {
                null
            } else if (identityItunes) {
                albumFromTrack.fetch(
                    artist = title,
                    track = artist.ifBlank { " " },
                    expectedDurationMs = input.durationMs,
                    allowMusicBrainzFallback = false,
                )
            } else {
                null
            }
            first to swapped
        }
        val (resA, resB) = identityLookup.value
        val scoreA = resA?.confidence ?: 0.0
        val scoreB = resB?.confidence ?: 0.0
        if (scoreB > scoreA) {
            val previousArtist = artist
            artist = title
            title = previousArtist
            mainAlRes = resB
            notes += "Artist/title swapped by getAlbumFromTrack score (B>A)."
        } else {
            mainAlRes = resA
        }

        val songResult: JSONObject? = mainAlRes?.songResult
        if (songResult != null) {
            sources += "iTunes song search"
            val iTunesArtist = songResult.optStr("artistName")
            val iTunesTitle = songResult.optStr("trackName")
            val similarity = metaSimilarity(
                "$artist $title",
                "${iTunesArtist.orEmpty()} ${iTunesTitle.orEmpty()}",
            )
            if (similarity >= 0.35 || artist.isMetaUnknownArtist()) {
                artist = iTunesArtist ?: artist
                title = iTunesTitle ?: title
            } else {
                notes += "iTunes result looked weak, so input title/artist were preserved."
            }
        } else if (mainAlRes != null && mainAlRes.confidence >= TRUSTED_ITUNES_CONFIDENCE) {
            mainAlRes.canonicalArtist?.takeIf(String::isNotBlank)?.let { artist = it }
            mainAlRes.canonicalTitle?.takeIf(String::isNotBlank)?.let { title = it }
            sources += "MusicBrainz recording search"
        }

        if (mainAlRes != null && mainAlRes.confidence >= TRUSTED_ITUNES_CONFIDENCE) {
            mainAlRes.colName?.takeIf(String::isNotBlank)?.let { matchedAlbum ->
                album = matchedAlbum
                notes += "Album resolved from trusted track match."
            }
        }

        val musicBrainzIdentified = songResult == null && mainAlRes != null && mainAlRes.confidence >= TRUSTED_ITUNES_CONFIDENCE
        fieldHealth.report(
            TagFieldHealth.IDENTITY,
            TagFieldHealth.ITUNES to TagFieldHealth.Run(identityItunes, songResult != null, identityLookup.conclusive),
            // MusicBrainz is only asked when iTunes found nothing, so it isn't judged on lookups it never saw.
            TagFieldHealth.MUSICBRAINZ to TagFieldHealth.Run(
                ran = identityMusicBrainz && (songResult == null || !identityItunes),
                useful = musicBrainzIdentified,
                conclusive = identityLookup.conclusive,
            ),
        )
        val datesFromItunes = fieldHealth.runs(TagFieldHealth.DATES, TagFieldHealth.ITUNES)
        var releaseDate = songResult?.optStr("releaseDate")?.takeIf { datesFromItunes }
        val itunesGenre = songResult?.optStr("primaryGenreName")
        val resolvedArtist = artist
        val resolvedTitle = title.withSpeedTagsFrom(requestedTitle)
        val resolvedAlbum = album
        val normalTrackDurationMs = if (isSpeedVariant(requestedTitle) && identityItunes) {
            fetchNormalTrackDuration(resolvedArtist, requestedTitle)
        } else {
            null
        }

        val genresLastFm = MetadataEnricherOption.TAGS_LAST_FM in options && fieldHealth.runs(TagFieldHealth.GENRES, TagFieldHealth.LAST_FM)
        val genresItunes = MetadataEnricherOption.TAGS_ITUNES in options && fieldHealth.runs(TagFieldHealth.GENRES, TagFieldHealth.ITUNES)
        val genresDiscogs = useDiscogs && fieldHealth.runs(TagFieldHealth.GENRES, TagFieldHealth.DISCOGS)
        val datesDiscogs = useDiscogs && fieldHealth.runs(TagFieldHealth.DATES, TagFieldHealth.DISCOGS)
        val genresMusicBrainz = fieldHealth.runs(TagFieldHealth.GENRES, TagFieldHealth.MUSICBRAINZ)
        val discogsForGenres = genresDiscogs && (existing == null || existing.genres.isEmpty())
        val discogsForDates = datesDiscogs && (existing == null || existing.releaseDate == null)
        var genresConclusive = true
        var discogsConclusive = true
        var artworkConclusive = identityLookup.conclusive
        var lyricsConclusive = true
        var relationsConclusive = true
        var artistImageConclusive = true

        onProgress("Fetching metadata and lyrics...")
        val parallel = coroutineScope {
            val genresDeferred = async {
                if (existing?.genres?.isNotEmpty() == true) {
                    GenresOutcome(existing.genres, listOf("Existing cache"))
                } else {
                    if (genresLastFm || genresItunes) {
                        val lookup = http.withOutcome {
                            genresFetcher.fetch(
                                resolvedArtist,
                                resolvedTitle,
                                itunesGenre,
                                useLastFm = genresLastFm,
                                useItunes = genresItunes,
                            )
                        }
                        genresConclusive = lookup.conclusive
                        lookup.value
                    } else GenresOutcome(emptyList(), emptyList())
                }
            }
            val artworkDeferred = async {
                val useItunesArtwork = MetadataEnricherOption.COVERS_ITUNES in options
                val useBandcampArtwork = MetadataEnricherOption.COVERS_BANDCAMP in options
                val useDeezerArtwork = MetadataEnricherOption.COVERS_DEEZER in options
                if (!useItunesArtwork && !useBandcampArtwork && !useCoverArtArchive && !useDeezerArtwork) {
                    ArtworkResult(existing?.artworkUrl, "Existing cache", existing?.releaseDate)
                } else {
                    val songArt = if (useItunesArtwork) {
                        songResult?.optStr("artworkUrl100")?.replace("100x100", "1000x1000")
                    } else {
                        null
                    }
                    val releaseId = mainAlRes?.musicBrainzReleaseId
                    val policy = behavior()
                    val lookup = http.withOutcome {
                        CoverSearch.first(
                            order = policy.orderedCoverSources,
                            race = policy.raceCovers,
                            http = http,
                            health = sourceHealth,
                            lookups = buildMap {
                                if (useDeezerArtwork) {
                                    put(CoverSource.DEEZER) {
                                        deezerCovers.fetchTrack(resolvedArtist, resolvedTitle, input.durationMs)
                                            ?: deezerCovers.fetchAlbum(resolvedArtist, resolvedAlbum)
                                    }
                                }
                                if (useItunesArtwork) {
                                    put(CoverSource.ITUNES) {
                                        songArt?.takeIf(String::isNotBlank)?.let { ArtworkResult(it, "iTunes song artwork", null) }
                                            ?: resolvedAlbum.takeIf(String::isNotBlank)?.let {
                                                artworkFetcher.fetch(resolvedArtist, it, useItunes = true, useBandcamp = false)
                                            }
                                    }
                                }
                                if (useBandcampArtwork && resolvedAlbum.isNotBlank()) {
                                    put(CoverSource.BANDCAMP) {
                                        artworkFetcher.fetch(resolvedArtist, resolvedAlbum, useItunes = false, useBandcamp = true)
                                    }
                                }
                                if (useMusicBrainz || useCoverArtArchive) {
                                    put(CoverSource.COVER_ART_ARCHIVE) {
                                        releaseId?.let(coverArtArchiveFetcher::fetchRelease)?.takeIf { !it.imageUrl.isNullOrBlank() }
                                            ?: if (useCoverArtArchive && resolvedAlbum.isNotBlank()) {
                                                coverArtArchiveFetcher.fetchAlbum(resolvedArtist, resolvedAlbum)
                                            } else {
                                                null
                                            }
                                    }
                                }
                            },
                        )
                    }
                    artworkConclusive = lookup.conclusive && identityLookup.conclusive
                    lookup.value ?: ArtworkResult(existing?.artworkUrl, "Existing cache", existing?.releaseDate)
                }
            }
            val lyricsDeferred = async {
                if (!existing?.lyrics.isNullOrBlank()) {
                    FetchedLyrics(existing.lyrics, listOf("Existing cache"))
                } else {
                    if (options.any { it.name.startsWith("LYRICS_") }) {
                        val lookup = http.withOutcome {
                            lyricsFetcher.fetchDetailed(
                                artist = resolvedArtist,
                                track = resolvedTitle,
                                playbackDurationMs = input.durationMs,
                                normalTrackDurationMs = normalTrackDurationMs,
                                enabledOptions = options,
                                settleAfterMs = LYRICS_SETTLE_MS,
                            )
                        }
                        lyricsConclusive = lookup.conclusive
                        lookup.value
                    } else FetchedLyrics(null, emptyList())
                }
            }
            val discogsDeferred = async {
                if (discogsForGenres || discogsForDates) {
                    val lookup = http.withOutcome { discogsFetcher.fetch(resolvedArtist, resolvedTitle, resolvedAlbum) }
                    discogsConclusive = lookup.conclusive
                    lookup.value
                } else null
            }
            val listenersDeferred = async {
                existing?.listeners ?: if (MetadataEnricherOption.TAGS_LAST_FM in options) {
                    listenersFetcher.fetchListeners(resolvedArtist)
                } else null
            }
            val trackInfoDeferred = async {
                if (existing?.trackSmallInfo != null || existing?.trackBigInfo != null) {
                    TrackInfo(
                        listeners = existing.listeners,
                        mbid = existing.artistMbid,
                        album = existing.album,
                        trackSmallInfo = existing.trackSmallInfo,
                        trackBigInfo = existing.trackBigInfo,
                    )
                } else {
                    if (MetadataEnricherOption.TAGS_LAST_FM in options) {
                        listenersFetcher.fetchTrackInfo(resolvedArtist, resolvedTitle)
                    } else null
                }
            }
            val relationsDeferred = async {
                val needsGenres = MetadataEnricherOption.TAGS_MUSICBRAINZ in options && existing?.genres.isNullOrEmpty()
                if ((existing?.artistMbid != null || existing?.wikidataId != null) && !needsGenres) {
                    ArtistRelations(
                        mbid = existing.artistMbid,
                        wikidataId = existing.wikidataId,
                        tumblrUrl = existing.tumblrUrl,
                        bandcampUrl = existing.bandcampUrl,
                    )
                } else {
                    if (MetadataEnricherOption.TAGS_MUSICBRAINZ in options ||
                        MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in options
                    ) {
                        val lookup = http.withOutcome { relationsFetcher.fetch(resolvedArtist) }
                        relationsConclusive = lookup.conclusive
                        lookup.value
                    } else ArtistRelations(null, null, null, null)
                }
            }
            val commentsDeferred = async {
                if (existing?.commentsFetchCompleted == true && existing.commentGroups.isNotEmpty()) {
                    CommunityCommentsFetchResult(
                        comments = existing.comments,
                        completed = true,
                        source = "Comments (Existing cache)",
                        providerComments = existing.commentGroups,
                    )
                } else {
                    val commentOptions = options.filter { it.name.startsWith("COMMENTS_") }.toSet()
                    if (commentOptions.isNotEmpty()) {
                        commentsFetcher.fetch(resolvedArtist, resolvedTitle, input.sourceUrl, commentOptions)
                    } else CommunityCommentsFetchResult(emptyList(), false, null, emptyList(), emptyMap())
                }
            }
            ParallelResults(
                genres = genresDeferred.await(),
                artwork = artworkDeferred.await(),
                discogs = discogsDeferred.await(),
                lyrics = lyricsDeferred.await(),
                listeners = listenersDeferred.await(),
                trackInfo = trackInfoDeferred.await(),
                relations = relationsDeferred.await(),
                comments = commentsDeferred.await(),
            )
        }

        onProgress("Finalizing metadata...")

        // Every genre source ran at once; they merge best first, so a missing Last.fm key just leaves the others.
        val hasGenreOption = MetadataEnricherOption.TAGS_LAST_FM in options || MetadataEnricherOption.TAGS_ITUNES in options
        var resolvedGenres = parallel.genres.genres
        val genresFromCache = parallel.genres.notes.contains("Existing cache")
        if (hasGenreOption) {
            notes += parallel.genres.notes
            if (parallel.genres.genres.isNotEmpty()) {
                sources += if (genresFromCache) "Genres (Existing cache)" else "Genres (${parallel.genres.sources.joinToString("/")})"
            }
        }
        val musicBrainzGenres = parallel.relations.genres
            .takeIf { MetadataEnricherOption.TAGS_MUSICBRAINZ in options && !genresFromCache && genresMusicBrainz }
        if (!musicBrainzGenres.isNullOrEmpty()) {
            val merged = (resolvedGenres + musicBrainzGenres).distinctBy(String::lowercase).take(MAX_MERGED_GENRES)
            if (merged.size > resolvedGenres.size) {
                resolvedGenres = merged
                sources += "Genres (MusicBrainz)"
            }
        }
        if (!genresFromCache) {
            fieldHealth.report(
                TagFieldHealth.GENRES,
                TagFieldHealth.LAST_FM to TagFieldHealth.Run(genresLastFm, "Last.fm" in parallel.genres.sources, genresConclusive),
                TagFieldHealth.ITUNES to TagFieldHealth.Run(
                    genresItunes && itunesGenre != null,
                    "iTunes" in parallel.genres.sources,
                    genresConclusive,
                ),
                TagFieldHealth.DISCOGS to TagFieldHealth.Run(
                    discogsForGenres,
                    parallel.discogs?.genres?.isNotEmpty() == true,
                    discogsConclusive,
                ),
                TagFieldHealth.MUSICBRAINZ to TagFieldHealth.Run(
                    ran = MetadataEnricherOption.TAGS_MUSICBRAINZ in options && genresMusicBrainz,
                    useful = !musicBrainzGenres.isNullOrEmpty(),
                ),
            )
        }
        parallel.discogs?.takeIf { discogsForGenres }?.let { discogs ->
            if (resolvedGenres.isEmpty() && discogs.genres.isNotEmpty()) {
                resolvedGenres = discogs.genres
                sources += "Genres (Discogs)"
            } else if (discogs.genres.isNotEmpty()) {
                val merged = (resolvedGenres + discogs.genres).distinctBy(String::lowercase).take(MAX_MERGED_GENRES)
                if (merged.size > resolvedGenres.size) {
                    resolvedGenres = merged
                    sources += "Styles (Discogs)"
                }
            }
        }

        var artworkUrl = parallel.artwork.imageUrl
        val hasArtworkOption = MetadataEnricherOption.COVERS_ITUNES in options ||
            MetadataEnricherOption.COVERS_BANDCAMP in options ||
            MetadataEnricherOption.COVERS_DEEZER in options ||
            useCoverArtArchive
        if (hasArtworkOption) {
            parallel.artwork.source?.let {
                val label = if (it == "Existing cache") "Artwork (Existing cache)" else it
                if (label !in sources) sources += label
            }
        }
        if (releaseDate == null && MetadataEnricherOption.TAGS_ITUNES in options && datesFromItunes) {
            releaseDate = parallel.artwork.releaseDate
        }
        val itunesDated = releaseDate != null
        if (releaseDate == null && discogsForDates) {
            releaseDate = parallel.discogs?.year?.also { sources += "Release year (Discogs)" }
        }
        fieldHealth.report(
            TagFieldHealth.DATES,
            TagFieldHealth.ITUNES to TagFieldHealth.Run(
                identityItunes && datesFromItunes && songResult != null,
                itunesDated,
                identityLookup.conclusive,
            ),
            TagFieldHealth.DISCOGS to TagFieldHealth.Run(discogsForDates, parallel.discogs?.year != null, discogsConclusive),
        )

        val hasLyricsOption = options.any { it.name.startsWith("LYRICS_") }
        var lyrics = parallel.lyrics.lyrics?.also {
            if (hasLyricsOption) {
                sources += "Lyrics (${parallel.lyrics.providers.joinToString()})"
            }
        }

        var listeners = parallel.listeners
        var trackSmallInfo: String? = null
        var trackBigInfo: String? = null
        var lastFmMbid: String? = null
        val hasLastFmTags = MetadataEnricherOption.TAGS_LAST_FM in options
        parallel.trackInfo?.let { info ->
            if (hasLastFmTags) {
                sources += "Last.fm track.getInfo"
                info.listeners?.let { listeners = it }
                trackSmallInfo = info.trackSmallInfo
                trackBigInfo = info.trackBigInfo
                lastFmMbid = info.mbid
                val hasTrustedTrackAlbum = mainAlRes?.let { match ->
                    match.confidence >= TRUSTED_ITUNES_CONFIDENCE && !match.colName.isNullOrBlank()
                } == true
                if (!hasTrustedTrackAlbum) {
                    info.album?.takeIf(String::isNotBlank)?.let { album = it }
                }
            }
        }
        if (listeners != null && hasLastFmTags) sources += "Listeners (Last.fm/SoundCloud)"

        val relations = parallel.relations
        val saveMusicBrainzTags = MetadataEnricherOption.TAGS_MUSICBRAINZ in options
        if (relations.mbid != null && saveMusicBrainzTags) {
            sources += "MusicBrainz artist relations"
        }

        var artistImage = if (!existing?.artistImageUrl.isNullOrBlank()) {
            ArtistImage(existing.artistImageUrl, "Existing cache", null)
        } else if (MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA !in options &&
            MetadataEnricherOption.ARTIST_IMAGES_DEEZER !in options
        ) {
            ArtistImage(null, null, null)
        } else {
            val lookup = http.withOutcome {
                artistImageFetcher.fetch(
                    name = artist,
                    wikidataId = relations.wikidataId.takeIf {
                        MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in options
                    },
                    tumblrUrl = relations.tumblrUrl.takeIf { MetadataEnricherOption.ARTIST_IMAGES_TUMBLR in options },
                    bandcampUrl = relations.bandcampUrl,
                    useDeezer = MetadataEnricherOption.ARTIST_IMAGES_DEEZER in options,
                )
            }
            artistImageConclusive = lookup.conclusive
            lookup.value
        }
        if (MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in options ||
            MetadataEnricherOption.ARTIST_IMAGES_DEEZER in options
        ) {
            artistImage.imageUrl?.let { sources += "Artist image (${artistImage.source})" }
            artistImage.error?.let { notes += "Artist image: $it" }
        }

        val commentsOutcome = parallel.comments
        var comments = commentsOutcome.comments
        var commentGroups = commentsOutcome.providerComments
        var commentsFetchCompleted = commentsOutcome.completed
        val hasCommentOption = options.any { it.name.startsWith("COMMENTS_") }
        if (commentsOutcome.completed && hasCommentOption) {
            if (commentsOutcome.attempts.isEmpty()) {
                commentsOutcome.source?.let { sources += it }
            } else {
                sources += commentsOutcome.attempts.filter { it.worked }.map { it.service }
            }
        }

        val customOutcomes = customProviders.filter { it.enabled }.map { provider ->
            customProviderFetcher.fetch(
                provider,
                MetadataInput(
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = input.durationMs,
                    sourceUrl = input.sourceUrl,
                ),
            )
        }
        customOutcomes.filter { it.worked }.forEach { outcome ->
            outcome.title?.let { title = it }
            outcome.artist?.let { artist = it }
            outcome.album?.let { album = it }
            outcome.releaseDate?.let { releaseDate = it }
            if (outcome.genres.isNotEmpty()) resolvedGenres = outcome.genres
            outcome.artworkUrl?.let { artworkUrl = it }
            outcome.artistImageUrl?.let {
                artistImage = ArtistImage(it, outcome.provider.name, null)
            }
            outcome.lyrics?.let { lyrics = it }
            if (outcome.comments.isNotEmpty()) {
                comments = (comments + outcome.comments).distinctBy { comment ->
                    Triple(comment.user.trim().lowercase(), comment.text.trim().lowercase(), comment.streamPositionMs)
                }
                val customComments = (commentGroups[CommentProvider.CUSTOM].orEmpty() + outcome.comments)
                    .distinctBy { comment ->
                        Triple(comment.user.trim().lowercase(), comment.text.trim().lowercase(), comment.streamPositionMs)
                    }
                commentGroups = commentGroups + (CommentProvider.CUSTOM to customComments)
                commentsFetchCompleted = true
            }
            sources += "Custom provider (${outcome.provider.name})"
        }
        customOutcomes.filterNot { it.worked }.forEach { outcome ->
            notes += "Custom provider ${outcome.provider.name}: ${outcome.error ?: "no usable data"}"
        }

        val artistCountry = existing?.artistCountry ?: if (MetadataEnricherOption.TAGS_MUSICBRAINZ in options) {
            fetchArtistCountry(artist)
        } else null
        if (artistCountry != null && MetadataEnricherOption.TAGS_MUSICBRAINZ in options) {
            if (existing?.artistCountry != null) {
                sources += "Artist country (Existing cache)"
            } else {
                sources += "MusicBrainz artist country"
            }
        }


        val requestFailures = http.failuresSince(httpCheckpoint)
        val failedServices = requestFailures.map { failure ->
            val (service, field) = failure.url.serviceAndField()
            SourceFailure(service, field, failure.message ?: failure.kind.name.lowercase())
        }.distinctBy { Triple(it.service, it.field, it.detail) }

        val silentProviders = customOutcomes.filterNot { it.answered }.mapTo(HashSet()) { it.provider.category }
        val unanswered = buildSet {
            fun check(kind: CustomProviderCategory, missing: Boolean, conclusive: Boolean) {
                if (missing && (!conclusive || kind in silentProviders)) add(kind)
            }
            check(CustomProviderCategory.LYRICS, lyrics.isNullOrBlank(), lyricsConclusive)
            check(CustomProviderCategory.COVERS, artworkUrl.isNullOrBlank(), artworkConclusive)
            check(CustomProviderCategory.TAGS, resolvedGenres.isEmpty(), genresConclusive && discogsConclusive && relationsConclusive)
            check(
                CustomProviderCategory.ARTIST_COVERS,
                artistImage.imageUrl.isNullOrBlank(),
                artistImageConclusive && relationsConclusive,
            )
            check(CustomProviderCategory.COMMENTS, comments.isEmpty(), commentsOutcome.attempts.all { it.answered })
        }
        val sourceAttempts = buildList {
            val commentServices = commentsOutcome.attempts.mapTo(mutableSetOf()) { it.service }
            sources.distinct()
                .filterNot { it in commentServices }
                .forEach { source ->
                    add(MetadataSourceAttempt(source, true, "worked"))
                }
            failedServices.forEach { failure ->
                add(MetadataSourceAttempt(failure.service, false, "${failure.field}: ${failure.detail}"))
            }
            commentsOutcome.attempts.forEach { attempt ->
                add(MetadataSourceAttempt(attempt.service, attempt.worked, attempt.detail))
            }
            customOutcomes.forEach { outcome ->
                add(
                    MetadataSourceAttempt(
                        service = "Custom: ${outcome.provider.name}",
                        worked = outcome.worked,
                        detail = outcome.error ?: "worked",
                    ),
                )
            }
        }

        val popularity: Double? = listeners?.takeIf { it > 1 }?.let { it.toDouble() / 1000.0 }

        MetadataResult(
            title = title.ifBlank { null }?.unescapeHtml(),
            artist = artist.ifBlank { null }?.unescapeHtml(),
            album = album.ifBlank { null }?.unescapeHtml(),
            artworkUrl = artworkUrl,
            lyrics = lyrics?.unescapeHtml(),
            releaseDate = releaseDate,
            genres = resolvedGenres.map { it.unescapeHtml() }.distinct(),
            artistMbid = when {
                saveMusicBrainzTags -> relations.mbid ?: lastFmMbid ?: existing?.artistMbid
                hasLastFmTags -> lastFmMbid ?: existing?.artistMbid
                else -> existing?.artistMbid
            },
            artistCountry = artistCountry,
            sources = sources.distinct(),
            notes = notes.map { it.unescapeHtml() },
            listeners = listeners,
            popularity = popularity,
            trackSmallInfo = trackSmallInfo?.unescapeHtml(),
            trackBigInfo = trackBigInfo?.unescapeHtml(),
            artistImageUrl = artistImage.imageUrl,
            artistImageSource = artistImage.source,
            wikidataId = if (saveMusicBrainzTags) relations.wikidataId else existing?.wikidataId,
            tumblrUrl = if (saveMusicBrainzTags) relations.tumblrUrl else existing?.tumblrUrl,
            bandcampUrl = if (saveMusicBrainzTags) relations.bandcampUrl else existing?.bandcampUrl,
            comments = comments,
            commentsFetchCompleted = commentsFetchCompleted,
            commentGroups = commentGroups,
            normalTrackDurationMs = normalTrackDurationMs,
            unanswered = unanswered,
            busySources = requestFailures.filter { it.kind == MetadataHttpFailureKind.OVERLOADED }
                .mapTo(LinkedHashSet()) { it.url.serviceAndField().first },
            sourceAttempts = sourceAttempts,
        ).also(::recordMetadataResult)
    }

    private fun recordLyricsLookup(
        found: Boolean,
        conclusive: Boolean,
        attempts: List<com.tanos.inami.model.LyricsSourceAttempt>,
    ) {
        attempts.forEach { telemetry("lyricsProvider", "${it.source}:${if (it.matched) "hit" else "miss"}") }
        if (found) attempts.filter { it.matched }.maxByOrNull { it.accuracyPercent }?.let { telemetry("lyricsChosen", it.source) }
        telemetry("lyricsLookup", if (found) "found" else if (conclusive) "notFound" else "error")
    }

    private fun recordMetadataResult(result: MetadataResult) {
        result.sourceAttempts.forEach { telemetry("metadataProvider", "${it.service}:${if (it.worked) "hit" else "miss"}") }
        result.sources.forEach { telemetry("metadataSource", it) }
        result.artistImageSource?.let { telemetry("artistImageSource", it) }
        telemetry("metadataLookup", if (result.sources.isNotEmpty()) "enriched" else "nothing")
    }

    suspend fun identifyTrack(
        artist: String,
        title: String,
        durationMs: Long,
        options: Set<MetadataEnricherOption>,
    ): TrackIdentity? = withContext(Dispatchers.IO) {
        val options = allowed(options)
        if (artist.isBlank() || title.isBlank()) return@withContext null
        fun TrackIdentity.isWanted() = creditsShareAct(artist, this.artist) && titlesAgree(title, this.title)
        val expectedDurationMs = durationMs.takeIf { it > 0L }
        if (MetadataEnricherOption.TAGS_ITUNES in options) {
            runCatching {
                albumFromTrack.fetch(artist, title, expectedDurationMs, allowItunes = true, allowMusicBrainzFallback = false)
            }.getOrNull()?.toIdentity("iTunes", options)?.takeIf { it.isWanted() }?.let { return@withContext it }
        }
        if (MetadataEnricherOption.TAGS_MUSICBRAINZ in options) {
            runCatching {
                albumFromTrack.fetch(artist, title, expectedDurationMs, allowItunes = false, allowMusicBrainzFallback = true)
            }.getOrNull()?.toIdentity("MusicBrainz", options)?.takeIf { it.isWanted() }?.let { return@withContext it }
        }
        if (MetadataEnricherOption.TAGS_LAST_FM in options) {
            runCatching { listenersFetcher.fetchTrackInfo(artist, title) }.getOrNull()
                ?.let { info ->
                    TrackIdentity(
                        artist = info.artist ?: return@let null,
                        title = info.title ?: return@let null,
                        album = info.album,
                        artworkUrl = null,
                        source = "Last.fm",
                    )
                }
                ?.takeIf { it.isWanted() }
                ?.let { return@withContext it }
        }
        null
    }

    private fun AlbumFromTrack.toIdentity(source: String, options: Set<MetadataEnricherOption>): TrackIdentity? {
        val identityArtist = canonicalArtist?.takeIf(String::isNotBlank) ?: return null
        val identityTitle = canonicalTitle?.takeIf(String::isNotBlank) ?: return null
        val itunesArtwork = songResult?.optStr("artworkUrl100")
            ?.takeIf { MetadataEnricherOption.COVERS_ITUNES in options }
            ?.replace("100x100", "600x600")
        val archiveArtwork = musicBrainzReleaseId
            ?.takeIf { itunesArtwork == null && MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE in options }
            ?.let { releaseId -> runCatching { coverArtArchiveFetcher.fetchRelease(releaseId).imageUrl }.getOrNull() }
        return TrackIdentity(
            artist = identityArtist,
            title = identityTitle,
            album = colName?.takeIf(String::isNotBlank),
            artworkUrl = itunesArtwork ?: archiveArtwork,
            source = source,
        )
    }

    /**
     * Deezer's cover for names that are already right, such as a scrobble's: one request instead of identifying the
     * song first. Null when Deezer is off, resting or not the user's choice to ask early; [fetchCover] then decides.
     */
    suspend fun quickTrackCover(
        artist: String,
        title: String,
        durationMs: Long?,
        options: Set<MetadataEnricherOption>,
    ): String? {
        if (MetadataEnricherOption.COVERS_DEEZER !in allowed(options)) return null
        val policy = behavior()
        val mayGoFirst = policy.raceCovers || policy.coverOrder == CoverSource.entries ||
            policy.orderedCoverSources.first() == CoverSource.DEEZER
        if (!mayGoFirst || sourceHealth.status(CoverSearch.HEALTH_AREA, CoverSource.DEEZER.label) == SourceHealthStatus.OFF) return null
        return withContext(Dispatchers.IO) {
            CoverSearch.first(
                order = listOf(CoverSource.DEEZER),
                race = false,
                http = http,
                health = sourceHealth,
                lookups = mapOf(
                    CoverSource.DEEZER to suspend {
                        deezerCovers.fetchTrack(artist.unescapeHtml().trim(), title.unescapeHtml().cleanTitle(), durationMs)
                    },
                ),
            )?.imageUrl
        }
    }

    /** Runs [lookup] and tells whether its sources really answered, so a dropped connection isn't taken for a miss. */
    suspend fun <T> withOutcome(lookup: suspend () -> T): RequestOutcome<T> = http.withOutcome(lookup)

    suspend fun fetchCover(
        input: MetadataInput,
        options: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
    ): CoverMatch? = rememberingMiss(
        key = coverMissKey("track", input.artist, input.title, input.album, input.durationMs, options, customProviders),
        kind = "track",
        found = { it.artworkUrl != null },
    ) { findCover(input, allowed(options), customProviders) }

    suspend fun fetchAlbumCover(
        artist: String,
        album: String,
        options: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
    ): String? = rememberingMiss(
        key = coverMissKey("album", artist, "", album, null, options, customProviders),
        kind = "album",
    ) { findAlbumCover(artist, album, allowed(options), customProviders) }

    private suspend fun <T : Any> rememberingMiss(
        key: String?,
        kind: String,
        found: (T) -> Boolean = { true },
        lookup: suspend () -> T?,
    ): T? = withContext(Dispatchers.IO) {
        if (key != null && coverMisses.isFresh(key)) {
            telemetry("coverLookup", "$kind:skippedKnownMiss")
            return@withContext null
        }
        val outcome = http.withOutcome { lookup() }
        if (key != null && outcome.value == null && outcome.conclusive) coverMisses.remember(key)
        val result = when {
            outcome.value?.let(found) == true -> "found"
            outcome.conclusive -> "miss"
            else -> "error"
        }
        telemetry("coverLookup", "$kind:$result")
        outcome.value
    }

    /** Custom providers report failures their own way, so their misses are never trusted. */
    private fun coverMissKey(
        kind: String,
        artist: String,
        title: String,
        album: String,
        durationMs: Long?,
        options: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
    ): String? {
        if (customProviders.any { it.enabled && it.category == CustomProviderCategory.COVERS }) return null
        val sources = options.filter { it.providerCategory == CustomProviderCategory.COVERS || it.name.startsWith("TAGS_") }
            .sorted().joinToString(",")
        return listOf(kind, artist.trim().lowercase(), title.trim().lowercase(), album.trim().lowercase(), (durationMs ?: 0L) / 1_000L, sources)
            .joinToString("|")
    }

    private suspend fun findCover(
        input: MetadataInput,
        options: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
    ): CoverMatch? = withContext(Dispatchers.IO) {
        val useItunesCovers = MetadataEnricherOption.COVERS_ITUNES in options
        val useItunesTags = MetadataEnricherOption.TAGS_ITUNES in options
        val useBandcamp = MetadataEnricherOption.COVERS_BANDCAMP in options
        val useMusicBrainz = MetadataEnricherOption.TAGS_MUSICBRAINZ in options
        val useCoverArtArchive = MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE in options
        val useDeezer = MetadataEnricherOption.COVERS_DEEZER in options
        val coverProviders = customProviders.filter { it.enabled && it.category == CustomProviderCategory.COVERS }
        if (!useItunesCovers && !useItunesTags && !useBandcamp && !useMusicBrainz && !useCoverArtArchive && !useDeezer &&
            coverProviders.isEmpty()
        ) {
            return@withContext null
        }
        var artist = input.artist.unescapeHtml().trim()
        var title = input.title.unescapeHtml().cleanTitle()
        var album = input.album.unescapeHtml().trim()
        val match = if (useItunesCovers || useItunesTags || useMusicBrainz || useCoverArtArchive) {
            albumFromTrack.fetch(
                artist = artist.ifBlank { " " },
                track = title,
                expectedDurationMs = input.durationMs,
                allowItunes = useItunesCovers || useItunesTags,
                allowMusicBrainzFallback = useMusicBrainz || useCoverArtArchive,
            )
        } else {
            null
        }
        val songResult = match?.songResult?.takeIf { song ->
            metaSimilarity("$artist $title", "${song.optStr("artistName").orEmpty()} ${song.optStr("trackName").orEmpty()}") >=
                COVER_MATCH_SIMILARITY
        }
        val trusted = match != null && match.confidence >= TRUSTED_ITUNES_CONFIDENCE &&
            (match.songResult == null || songResult != null)
        if (trusted && match != null) {
            match.canonicalArtist?.takeIf(String::isNotBlank)?.let { artist = it }
            match.canonicalTitle?.takeIf(String::isNotBlank)?.let { title = it }
            match.colName?.takeIf(String::isNotBlank)?.let { album = it }
        }
        val songArt = songResult?.optStr("artworkUrl100")?.replace("100x100", "1000x1000")?.takeIf { useItunesCovers }
        val coverArtist = artist
        val coverAlbum = album
        val lookup = MetadataInput(title = title, artist = artist, album = album, durationMs = input.durationMs)
        val policy = behavior()
        val artwork = CoverSearch.first(
            order = policy.orderedCoverSources,
            race = policy.raceCovers,
            http = http,
            health = sourceHealth,
            lookups = buildMap {
                if (useDeezer) {
                    put(CoverSource.DEEZER) {
                        deezerCovers.fetchTrack(coverArtist, title, input.durationMs)
                            ?: deezerCovers.fetchAlbum(coverArtist, coverAlbum)
                    }
                }
                if (useItunesCovers) {
                    put(CoverSource.ITUNES) {
                        songArt?.takeIf(String::isNotBlank)?.let { ArtworkResult(it, "iTunes song artwork", null) }
                            ?: coverAlbum.takeIf(String::isNotBlank)?.let {
                                artworkFetcher.fetch(coverArtist, it, useItunes = true, useBandcamp = false)
                            }
                    }
                }
                if (useBandcamp && coverAlbum.isNotBlank()) {
                    put(CoverSource.BANDCAMP) { artworkFetcher.fetch(coverArtist, coverAlbum, useItunes = false, useBandcamp = true) }
                }
                if (useMusicBrainz || useCoverArtArchive) {
                    put(CoverSource.COVER_ART_ARCHIVE) {
                        match?.takeIf { trusted }?.musicBrainzReleaseId?.let(coverArtArchiveFetcher::fetchRelease)
                            ?.takeIf { !it.imageUrl.isNullOrBlank() }
                            ?: if (useCoverArtArchive && coverAlbum.isNotBlank()) coverArtArchiveFetcher.fetchAlbum(coverArtist, coverAlbum) else null
                    }
                }
                if (coverProviders.isNotEmpty()) {
                    put(CoverSource.CUSTOM) {
                        coverProviders.firstNotNullOfOrNull { provider ->
                            customProviderFetcher.fetch(provider, lookup).takeIf { it.worked }?.artworkUrl?.takeIf(String::isNotBlank)
                        }?.let { ArtworkResult(it, "Custom provider", null) }
                    }
                }
            },
        )?.imageUrl
        if (!trusted && artwork.isNullOrBlank()) return@withContext null
        CoverMatch(
            artist = artist,
            title = title,
            album = album.takeIf(String::isNotBlank),
            artworkUrl = artwork?.takeIf(String::isNotBlank),
            durationMs = songResult?.optLong("trackTimeMillis", 0L) ?: 0L,
        )
    }

    private suspend fun findAlbumCover(
        artist: String,
        album: String,
        options: Set<MetadataEnricherOption>,
        customProviders: List<CustomMetadataProvider>,
    ): String? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.unescapeHtml().trim()
        val cleanAlbum = album.unescapeHtml().trim()
        if (cleanAlbum.isBlank()) return@withContext null
        val providers = customProviders.filter { it.enabled && it.category == CustomProviderCategory.COVERS }
        val policy = behavior()
        CoverSearch.first(
            order = policy.orderedCoverSources,
            race = policy.raceCovers,
            http = http,
            health = sourceHealth,
            lookups = buildMap {
                if (MetadataEnricherOption.COVERS_DEEZER in options) {
                    put(CoverSource.DEEZER) { deezerCovers.fetchAlbum(cleanArtist, cleanAlbum) }
                }
                if (MetadataEnricherOption.COVERS_ITUNES in options) {
                    put(CoverSource.ITUNES) { artworkFetcher.fetch(cleanArtist, cleanAlbum, useItunes = true, useBandcamp = false) }
                }
                if (MetadataEnricherOption.COVERS_BANDCAMP in options) {
                    put(CoverSource.BANDCAMP) { artworkFetcher.fetch(cleanArtist, cleanAlbum, useItunes = false, useBandcamp = true) }
                }
                if (MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE in options) {
                    put(CoverSource.COVER_ART_ARCHIVE) { coverArtArchiveFetcher.fetchAlbum(cleanArtist, cleanAlbum) }
                }
                if (providers.isNotEmpty()) {
                    put(CoverSource.CUSTOM) {
                        providers.firstNotNullOfOrNull { provider ->
                            customProviderFetcher.fetch(provider, MetadataInput(title = cleanAlbum, artist = cleanArtist, album = cleanAlbum))
                                .takeIf { it.worked }?.artworkUrl?.takeIf(String::isNotBlank)
                        }?.let { ArtworkResult(it, "Custom provider", null) }
                    }
                }
            },
        )?.imageUrl
    }

    suspend fun fetchArtistImage(name: String, options: Set<MetadataEnricherOption>): String? = withContext(Dispatchers.IO) {
        val options = allowed(options)
        val artist = name.unescapeHtml().trim()
        if (artist.isBlank()) return@withContext null
        val useWikimedia = MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA in options
        val useDeezer = MetadataEnricherOption.ARTIST_IMAGES_DEEZER in options
        if (!useWikimedia && !useDeezer) return@withContext null
        val policy = behavior()
        val lookups = buildMap<CoverSource, suspend () -> ArtworkResult?> {
            policy.orderedArtistImageSources.forEach { source ->
                when (source) {
                    ArtistImageSource.DEEZER -> if (useDeezer) put(slotFor(size)) {
                        artistImageFetcher.fetch(name = artist, wikidataId = null, tumblrUrl = null, bandcampUrl = null, useDeezer = true)
                            .imageUrl?.let { ArtworkResult(it, "Deezer", null) }
                    }
                    ArtistImageSource.WIKIMEDIA -> if (useWikimedia) put(slotFor(size)) {
                        val relations = relationsFetcher.fetch(artist)
                        artistImageFetcher.fetch(
                            name = artist,
                            wikidataId = relations.wikidataId,
                            tumblrUrl = relations.tumblrUrl.takeIf { MetadataEnricherOption.ARTIST_IMAGES_TUMBLR in options },
                            bandcampUrl = relations.bandcampUrl,
                            useDeezer = false,
                        ).imageUrl?.let { ArtworkResult(it, "Wikimedia", null) }
                    }
                }
            }
        }
        CoverSearch.first(CoverSource.entries, policy.raceArtistImages, lookups, http)
            .also { found -> telemetry("artistImageSource", found?.takeIf { !it.imageUrl.isNullOrBlank() }?.source ?: "miss") }
            ?.imageUrl?.takeIf(String::isNotBlank)
    }

    private suspend fun fetchNormalTrackDuration(artist: String, versionTitle: String): Long? {
        val normalTitle = normalVersionTitle(versionTitle)
        if (normalTitle.isBlank()) return null
        return albumFromTrack.fetch(
            artist.ifBlank { " " },
            normalTitle,
            allowMusicBrainzFallback = false,
        )
            ?.songResult
            ?.optLong("trackTimeMillis", 0L)
            ?.takeIf { it > 0L }
    }

    private suspend fun fetchArtistCountry(artist: String): String? {
        if (artist.isBlank() || artist.isMetaUnknownArtist()) return null
        musicBrainzRateLimit()
        val url = "https://musicbrainz.org/ws/2/artist?query=artist:${artist.metaEncoded()}&fmt=json&limit=1"
        return http.getJson(url)
            ?.optJSONArray("artists")
            ?.optJSONObject(0)
            ?.optStr("country")
    }
}

data class LyricsLookup(
    val result: OnlineLyricsResult?,
    val conclusive: Boolean,
    val attempts: List<com.tanos.inami.model.LyricsSourceAttempt> = emptyList(),
)

data class TrackIdentity(
    val artist: String,
    val title: String,
    val album: String?,
    val artworkUrl: String?,
    val source: String,
)

private data class SourceFailure(val service: String, val field: String, val detail: String)

private fun String.serviceAndField(): Pair<String, String> {
    val value = lowercase()
    return when {
        "lrclib" in value -> "LRCLIB" to "lyrics"
        "vocadb" in value -> "VocaDB" to "lyrics"
        "unison.betterlyrics.org" in value -> "Unison" to "lyrics"
        "api.deezer.com/search/album" in value -> "Deezer" to "artwork"
        "api.deezer.com/search?" in value -> "Deezer" to "recording"
        "coverartarchive.org" in value || "musicbrainz.org/ws/2/release-group" in value -> "Cover Art Archive" to "artwork"
        "api.discogs.com" in value -> "Discogs" to "genres"
        "itunes.apple.com" in value && "entity=album" in value -> "iTunes" to "artwork"
        "itunes.apple.com" in value -> "iTunes" to "track metadata"
        "artist.gettoptags" in value -> "Last.fm" to "genres"
        "track.getinfo" in value -> "Last.fm" to "track details"
        "last.fm" in value && "shoutbox" in value -> "Last.fm" to "comments"
        "last.fm" in value || "audioscrobbler" in value -> "Last.fm" to "listeners"
        "musicbrainz.org" in value -> "MusicBrainz" to "artist metadata"
        "wikidata.org" in value || "wikimedia.org" in value -> "Wikimedia" to "artist image"
        "tumblr.com" in value -> "Tumblr" to "artist image"
        else -> substringAfter("://").substringBefore('/').ifBlank { "A source" } to "song info"
    }
}

open class MetadataEnrichmentException(message: String) : Exception(message)
class MetadataNetworkException : MetadataEnrichmentException("No internet connection")
class MetadataOverloadedException(val source: String) : MetadataEnrichmentException("$source is busy")
class CommentsFetchException(message: String) : MetadataEnrichmentException(message)

private const val TRUSTED_ITUNES_CONFIDENCE = 0.70

private const val LYRICS_SETTLE_MS = 2_500L

private const val COVER_MATCH_SIMILARITY = 0.5
private const val MAX_MERGED_GENRES = 8
private const val COVER_MISS_TTL_MS = 6 * 60 * 60_000L
private const val COVER_MISS_CAPACITY = 1_024

private data class ParallelResults(
    val genres: GenresOutcome,
    val artwork: ArtworkResult,
    val discogs: DiscogsRelease?,
    val lyrics: FetchedLyrics,
    val listeners: Long?,
    val trackInfo: com.tanos.inami.data.metadata.fetchers.TrackInfo?,
    val relations: com.tanos.inami.data.metadata.fetchers.ArtistRelations,
    val comments: CommunityCommentsFetchResult,
)

private fun String.cleanTitle(): String {
    return trim().replace(Regex("\\.(opus|mp3|flac|m4a|wav)$", RegexOption.IGNORE_CASE), "")
}

private fun splitTitle(title: String): Pair<String, String>? {
    val parts = title.split(Regex("\\s[-–—]{1,2}\\s"), limit = 2).map { it.trim() }
    if (parts.size < 2 || parts.any { it.isBlank() }) return null
    if (com.tanos.inami.common.TrackMatching.isVersionSuffix(parts[1])) return null
    return parts[0] to parts[1]
}

private fun slotFor(index: Int): CoverSource = CoverSource.entries[index]
