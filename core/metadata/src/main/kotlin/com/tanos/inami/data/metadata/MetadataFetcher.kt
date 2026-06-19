package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.fetchers.AlbumFromTrack
import com.tanos.inami.data.metadata.fetchers.AlbumFromTrackFetcher
import com.tanos.inami.data.metadata.fetchers.ArtistImageFetcher
import com.tanos.inami.data.metadata.fetchers.ArtistRelationsFetcher
import com.tanos.inami.data.metadata.fetchers.ArtworkFetcher
import com.tanos.inami.data.metadata.fetchers.ArtworkResult
import com.tanos.inami.data.metadata.fetchers.GenresFetcher
import com.tanos.inami.data.metadata.fetchers.FetchedLyrics
import com.tanos.inami.data.metadata.fetchers.ListenersFetcher
import com.tanos.inami.data.metadata.fetchers.LyricsFetcher
import com.tanos.inami.data.metadata.fetchers.OnlineLyricsResult
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.data.metadata.fetchers.ShoutboxCommentsFetcher
import com.tanos.inami.data.metadata.fetchers.ShoutboxFetchResult
import com.tanos.inami.data.metadata.fetchers.optStr
import com.tanos.inami.data.metadata.fetchers.ArtistImage
import com.tanos.inami.data.metadata.fetchers.ArtistRelations
import com.tanos.inami.data.metadata.fetchers.GenresOutcome
import com.tanos.inami.data.metadata.fetchers.TrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class MetadataFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build(),
    private val musicBrainzRateLimit: suspend () -> Unit = {},
    private val lastFmApiKey: () -> String = { "" },
) {
    private val http = MetadataHttp(client)
    private val albumFromTrack = AlbumFromTrackFetcher(http, musicBrainzRateLimit)
    private val lyricsFetcher = LyricsFetcher(http)
    private val artworkFetcher = ArtworkFetcher(http)
    private val genresFetcher = GenresFetcher(http, lastFmApiKey)
    private val listenersFetcher = ListenersFetcher(http, lastFmApiKey)
    private val relationsFetcher = ArtistRelationsFetcher(http, musicBrainzRateLimit)
    private val artistImageFetcher = ArtistImageFetcher(http)
    private val commentsFetcher = ShoutboxCommentsFetcher(http)

    fun cancelActiveRequests() {
        http.cancelActiveRequests()
    }

    suspend fun fetchSongComments(artist: String, title: String): List<SongComment> =
        withContext(Dispatchers.IO) {
            commentsFetcher.fetchSongComments(artist, title)
        }

    suspend fun fetchArtistComments(name: String): List<SongComment> =
        withContext(Dispatchers.IO) {
            commentsFetcher.fetchArtistComments(name)
        }

    suspend fun fetchLyrics(
        artist: String,
        title: String,
        playbackDurationMs: Long? = null,
        knownNormalDurationMs: Long? = null,
        allowItunesDurationLookup: Boolean = false,
        onFirstResult: suspend (String) -> Unit = {},
    ): OnlineLyricsResult? =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.cleanTitle()
            val normalDuration = knownNormalDurationMs ?: if (allowItunesDurationLookup && isSpeedVariant(cleanTitle)) {
                fetchNormalTrackDuration(artist.trim(), cleanTitle)
            } else {
                null
            }
            lyricsFetcher.fetch(
                artist = artist.trim(),
                track = cleanTitle,
                playbackDurationMs = playbackDurationMs,
                normalTrackDurationMs = normalDuration,
                onFirstResult = onFirstResult,
            )?.let { OnlineLyricsResult(it, normalDuration) }
        }

    suspend fun fetch(
        input: MetadataInput,
        existing: MetadataResult? = null,
        onProgress: (String) -> Unit = {},
    ): MetadataResult = withContext(Dispatchers.IO) {
        val httpCheckpoint = http.checkpoint()
        val notes = mutableListOf<String>()
        val sources = mutableListOf<String>()
        var title = input.title.cleanTitle()
        val requestedTitle = title
        var artist = input.artist.trim()
        var album = input.album.trim()

        onProgress("Identifying track...")
        if (artist.isMetaUnknownArtist()) {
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
                    val tryA = albumFromTrack.fetch(p0, p1)
                    if (tryA != null && (tryA.colName != null || tryA.songResult != null)) {
                        artist = p0
                        title = p1
                        notes += "Split artist/title resolved by getAlbumFromTrack A."
                    } else {
                        val tryB = albumFromTrack.fetch(p1, p0)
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
        val resA = albumFromTrack.fetch(artist.ifBlank { " " }, title)
        val resB = albumFromTrack.fetch(title, artist.ifBlank { " " })
        val scoreA = if (resA != null && (resA.colName != null || resA.songResult != null)) 1 else 0
        val scoreB = if (resB != null && (resB.colName != null || resB.songResult != null)) 1 else 0
        if (scoreB > scoreA) {
            val prevArtist = artist
            artist = title
            title = prevArtist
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
            val sim = metaSimilarity("$artist $title", "${iTunesArtist.orEmpty()} ${iTunesTitle.orEmpty()}")
            if (sim >= 0.35 || artist.isMetaUnknownArtist()) {
                artist = iTunesArtist ?: artist
                title = iTunesTitle ?: title
            } else {
                notes += "iTunes result looked weak, so input title/artist were preserved."
            }
        }

        if (album.isBlank() || hasFaultyUnicode(album) || album.equals("Unknown Album", true)) {
            val fromTrack = mainAlRes?.colName
            if (fromTrack != null) {
                album = fromTrack
                notes += "Album resolved from getAlbumFromTrack (quality gate)."
            }
        }

        var releaseDate = songResult?.optStr("releaseDate")
        val itunesGenre = songResult?.optStr("primaryGenreName")
        val resolvedArtist = artist
        val resolvedTitle = title
        val resolvedAlbum = album
        val normalTrackDurationMs = if (isSpeedVariant(requestedTitle)) {
            fetchNormalTrackDuration(resolvedArtist, requestedTitle)
        } else {
            null
        }

        onProgress("Fetching metadata and lyrics...")
        val parallel = coroutineScope {
            val genresDeferred = async {
                if (existing?.genres?.isNotEmpty() == true) {
                    GenresOutcome(existing.genres, listOf("Existing cache"))
                } else {
                    genresFetcher.fetch(resolvedArtist, resolvedTitle, itunesGenre)
                }
            }
            val artworkDeferred = async {
                if (!existing?.artworkUrl.isNullOrBlank()) {
                    ArtworkResult(existing.artworkUrl, "Existing cache", existing.releaseDate)
                } else {
                    val songArt = songResult?.optStr("artworkUrl100")?.replace("100x100", "1000x1000")
                    when {
                        songArt != null -> ArtworkResult(songArt, "iTunes song artwork", null)
                        resolvedAlbum.isNotBlank() -> artworkFetcher.fetch(resolvedArtist, resolvedAlbum)
                        else -> ArtworkResult(null, null, null)
                    }
                }
            }
            val lyricsDeferred = async {
                if (!existing?.lyrics.isNullOrBlank()) {
                    FetchedLyrics(existing.lyrics, listOf("Existing cache"))
                } else {
                    lyricsFetcher.fetchDetailed(
                        artist = resolvedArtist,
                        track = resolvedTitle,
                        playbackDurationMs = input.durationMs,
                        normalTrackDurationMs = normalTrackDurationMs,
                    )
                }
            }
            val listenersDeferred = async {
                existing?.listeners ?: listenersFetcher.fetchListeners(resolvedArtist)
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
                    listenersFetcher.fetchTrackInfo(resolvedArtist, resolvedTitle)
                }
            }
            val relationsDeferred = async {
                if (existing?.artistMbid != null || existing?.wikidataId != null) {
                    ArtistRelations(
                        mbid = existing.artistMbid,
                        wikidataId = existing.wikidataId,
                        tumblrUrl = existing.tumblrUrl,
                        bandcampUrl = existing.bandcampUrl,
                    )
                } else {
                    relationsFetcher.fetch(resolvedArtist)
                }
            }
            val commentsDeferred = async {
                if (existing?.commentsFetchCompleted == true) {
                    ShoutboxFetchResult(existing.comments, completed = true)
                } else {
                    commentsFetcher.fetchSongCommentsResult(resolvedArtist, resolvedTitle)
                }
            }
            ParallelResults(
                genres = genresDeferred.await(),
                artwork = artworkDeferred.await(),
                lyrics = lyricsDeferred.await(),
                listeners = listenersDeferred.await(),
                trackInfo = trackInfoDeferred.await(),
                relations = relationsDeferred.await(),
                comments = commentsDeferred.await(),
            )
        }

        onProgress("Finalizing metadata...")

        notes += parallel.genres.notes
        if (parallel.genres.genres.isNotEmpty()) sources += "Genres (Last.fm/iTunes)"

        val artworkUrl = parallel.artwork.imageUrl
        parallel.artwork.source?.let { if (it !in sources) sources += it }
        if (releaseDate == null) releaseDate = parallel.artwork.releaseDate

        val lyrics = parallel.lyrics.lyrics?.also {
            sources += "Lyrics (${parallel.lyrics.providers.joinToString()})"
        }

        var listeners = parallel.listeners
        var trackSmallInfo: String? = null
        var trackBigInfo: String? = null
        var lastFmMbid: String? = null
        parallel.trackInfo?.let { info ->
            sources += "Last.fm track.getInfo"
            info.listeners?.let { listeners = it }
            trackSmallInfo = info.trackSmallInfo
            trackBigInfo = info.trackBigInfo
            lastFmMbid = info.mbid
            if (album.isBlank()) info.album?.let { album = it }
        }
        if (listeners != null) sources += "Listeners (Last.fm/SoundCloud)"

        val relations = parallel.relations
        if (relations.mbid != null) sources += "MusicBrainz artist relations"

        val artistImage = if (!existing?.artistImageUrl.isNullOrBlank()) {
            ArtistImage(existing.artistImageUrl, "Existing cache", null)
        } else {
            artistImageFetcher.fetch(
                name = artist,
                wikidataId = relations.wikidataId,
                tumblrUrl = relations.tumblrUrl,
                bandcampUrl = relations.bandcampUrl,
            )
        }
        artistImage.imageUrl?.let { sources += "Artist image (${artistImage.source})" }
        artistImage.error?.let { notes += "Artist image: $it" }

        val commentsOutcome = parallel.comments
        val comments = commentsOutcome.comments
        if (commentsOutcome.completed) {
            if (existing?.commentsFetchCompleted == true) {
                sources += "Comments (Existing cache)"
            } else if (comments.isEmpty()) {
                sources += "Last.fm shoutbox (no comments)"
            } else {
                sources += "Last.fm shoutbox"
            }
        }

        val artistCountry = existing?.artistCountry ?: fetchArtistCountry(artist)
        if (artistCountry != null) {
            if (existing?.artistCountry != null) {
                sources += "Artist country (Existing cache)"
            } else {
                sources += "MusicBrainz artist country"
            }
        }

        val requestFailures = http.failuresSince(httpCheckpoint)
        val lastFmFailures = requestFailures.filter { it.isLastFm }
        if (lastFmFailures.isNotEmpty()) {
            notes += LAST_FM_RETRY_NOTE
        }
        val failedServices = requestFailures.map { failure ->
            val (service, field) = failure.url.serviceAndField()
            SourceFailure(service, field, failure.message ?: failure.kind.name.lowercase())
        }.distinctBy { Triple(it.service, it.field, it.detail) }

        val missingFields = buildList {
            if (lyrics == null && failedServices.any { it.field == "lyrics" }) add("lyrics")
            if (artworkUrl == null && failedServices.any { it.field == "artwork" }) add("artwork")
            if (parallel.genres.genres.isEmpty() && failedServices.any { it.field == "genres" }) add("genres")
            if (artistImage.imageUrl == null && failedServices.any { it.field == "artist image" }) add("artist image")
            if (listeners == null && failedServices.any { it.field == "listeners" }) add("listeners")
            if (!commentsOutcome.completed) add("comments")
        }
        if (missingFields.isNotEmpty()) notes += DEFERRED_SOURCE_RETRY_NOTE
        val sourceAttempts = buildList {
            sources.distinct().forEach { source ->
                add(MetadataSourceAttempt(source, true, "worked"))
            }
            failedServices.forEach { failure ->
                add(MetadataSourceAttempt(failure.service, false, "${failure.field}: ${failure.detail}"))
            }
            commentsOutcome.diagnostic?.let { diagnostic ->
                add(MetadataSourceAttempt("Last.fm shoutbox", false, "comments: $diagnostic"))
            }
        }

        val popularity: Double? = listeners?.takeIf { it > 1 }?.let { it.toDouble() / 1000.0 }

        MetadataResult(
            title = title.ifBlank { null },
            artist = artist.ifBlank { null },
            album = album.ifBlank { null },
            artworkUrl = artworkUrl,
            lyrics = lyrics,
            releaseDate = releaseDate,
            genres = parallel.genres.genres.distinct(),
            artistMbid = relations.mbid ?: lastFmMbid,
            artistCountry = artistCountry,
            sources = sources.distinct(),
            notes = notes,
            listeners = listeners,
            popularity = popularity,
            trackSmallInfo = trackSmallInfo,
            trackBigInfo = trackBigInfo,
            artistImageUrl = artistImage.imageUrl,
            artistImageSource = artistImage.source,
            wikidataId = relations.wikidataId,
            tumblrUrl = relations.tumblrUrl,
            bandcampUrl = relations.bandcampUrl,
            comments = comments,
            commentsFetchCompleted = commentsOutcome.completed,
            normalTrackDurationMs = normalTrackDurationMs,
            missingFields = missingFields,
            sourceAttempts = sourceAttempts,
        )
    }

    companion object {
        const val LAST_FM_RETRY_NOTE = "Last.fm source unavailable; retry after batch cooldown."
        const val DEFERRED_SOURCE_RETRY_NOTE = "Some metadata sources were unavailable; retry after batch cooldown."
    }

    private suspend fun fetchNormalTrackDuration(artist: String, versionTitle: String): Long? {
        val normalTitle = normalVersionTitle(versionTitle)
        if (normalTitle.isBlank()) return null
        return albumFromTrack.fetch(artist.ifBlank { " " }, normalTitle)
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

private data class SourceFailure(val service: String, val field: String, val detail: String)

private fun String.serviceAndField(): Pair<String, String> {
    val value = lowercase()
    return when {
        "lrclib" in value -> "LRCLIB" to "lyrics"
        "music.163.com" in value -> "NetEase" to "lyrics"
        "vocadb" in value -> "VocaDB" to "lyrics"
        "itunes.apple.com" in value && "entity=album" in value -> "iTunes" to "artwork"
        "itunes.apple.com" in value -> "iTunes" to "track metadata"
        "bandcamp.com/album" in value -> "Bandcamp" to "artwork"
        "artist.gettoptags" in value -> "Last.fm" to "genres"
        "track.getinfo" in value -> "Last.fm" to "track details"
        "last.fm" in value && "shoutbox" in value -> "Last.fm" to "comments"
        "last.fm" in value || "audioscrobbler" in value -> "Last.fm" to "listeners"
        "musicbrainz.org" in value -> "MusicBrainz" to "artist metadata"
        "wikidata.org" in value || "wikimedia.org" in value -> "Wikimedia" to "artist image"
        "tumblr.com" in value -> "Tumblr" to "artist image"
        else -> substringAfter("://").substringBefore('/').ifBlank { "Metadata provider" } to "metadata"
    }
}

open class MetadataEnrichmentException(message: String) : Exception(message)
class MetadataNetworkException : MetadataEnrichmentException("No internet connection")
class MetadataOverloadedException : MetadataEnrichmentException("Metadata provider overloaded")

private data class ParallelResults(
    val genres: GenresOutcome,
    val artwork: ArtworkResult,
    val lyrics: FetchedLyrics,
    val listeners: Long?,
    val trackInfo: com.tanos.inami.data.metadata.fetchers.TrackInfo?,
    val relations: com.tanos.inami.data.metadata.fetchers.ArtistRelations,
    val comments: ShoutboxFetchResult,
)

private fun String.cleanTitle(): String {
    return trim().replace(Regex("\\.(opus|mp3|flac|m4a|wav)$", RegexOption.IGNORE_CASE), "")
}

private fun splitTitle(title: String): Pair<String, String>? {
    val parts = title.split(Regex("\\s[-–—]{1,2}\\s"), limit = 2).map { it.trim() }
    if (parts.size < 2 || parts.any { it.isBlank() }) return null
    return parts[0] to parts[1]
}
