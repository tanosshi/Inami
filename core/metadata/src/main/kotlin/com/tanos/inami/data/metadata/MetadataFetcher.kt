package com.tanos.inami.data.metadata

import com.tanos.inami.data.metadata.fetchers.AlbumFromTrack
import com.tanos.inami.data.metadata.fetchers.AlbumFromTrackFetcher
import com.tanos.inami.data.metadata.fetchers.ArtistImageFetcher
import com.tanos.inami.data.metadata.fetchers.ArtistRelationsFetcher
import com.tanos.inami.data.metadata.fetchers.ArtworkFetcher
import com.tanos.inami.data.metadata.fetchers.ArtworkResult
import com.tanos.inami.data.metadata.fetchers.GenresFetcher
import com.tanos.inami.data.metadata.fetchers.ListenersFetcher
import com.tanos.inami.data.metadata.fetchers.LyricsFetcher
import com.tanos.inami.data.metadata.fetchers.OnlineLyricsResult
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.data.metadata.fetchers.ShoutboxCommentsFetcher
import com.tanos.inami.data.metadata.fetchers.optStr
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
        onProgress: (String) -> Unit = {},
    ): MetadataResult = withContext(Dispatchers.IO) {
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
            val genresDeferred = async { genresFetcher.fetch(resolvedArtist, resolvedTitle, itunesGenre) }
            val artworkDeferred = async {
                val songArt = songResult?.optStr("artworkUrl100")?.replace("100x100", "1000x1000")
                when {
                    songArt != null -> ArtworkResult(songArt, "iTunes song artwork", null)
                    resolvedAlbum.isNotBlank() -> artworkFetcher.fetch(resolvedArtist, resolvedAlbum)
                    else -> ArtworkResult(null, null, null)
                }
            }
            val lyricsDeferred = async {
                lyricsFetcher.fetch(
                    artist = resolvedArtist,
                    track = resolvedTitle,
                    playbackDurationMs = input.durationMs,
                    normalTrackDurationMs = normalTrackDurationMs,
                )
            }
            val listenersDeferred = async { listenersFetcher.fetchListeners(resolvedArtist) }
            val trackInfoDeferred = async { listenersFetcher.fetchTrackInfo(resolvedArtist, resolvedTitle) }
            val relationsDeferred = async { relationsFetcher.fetch(resolvedArtist) }
            val commentsDeferred = async { commentsFetcher.fetchSongComments(resolvedArtist, resolvedTitle) }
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

        val lyrics = parallel.lyrics?.also { sources += "Lyrics (LRCLIB/Musixmatch/VocaDB/NetEase/QQ)" }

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

        val artistImage = artistImageFetcher.fetch(
            name = artist,
            wikidataId = relations.wikidataId,
            tumblrUrl = relations.tumblrUrl,
            bandcampUrl = relations.bandcampUrl,
        )
        artistImage.imageUrl?.let { sources += "Artist image (${artistImage.source})" }
        artistImage.error?.let { notes += "Artist image: $it" }

        val comments = parallel.comments
        if (comments.isNotEmpty()) sources += "Last.fm shoutbox"

        val artistCountry = fetchArtistCountry(artist)
        if (artistCountry != null) sources += "MusicBrainz artist country"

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
            normalTrackDurationMs = normalTrackDurationMs,
        )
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

private data class ParallelResults(
    val genres: com.tanos.inami.data.metadata.fetchers.GenresOutcome,
    val artwork: ArtworkResult,
    val lyrics: String?,
    val listeners: Long?,
    val trackInfo: com.tanos.inami.data.metadata.fetchers.TrackInfo?,
    val relations: com.tanos.inami.data.metadata.fetchers.ArtistRelations,
    val comments: List<SongComment>,
)

private fun String.cleanTitle(): String {
    return trim().replace(Regex("\\.(opus|mp3|flac|m4a|wav)$", RegexOption.IGNORE_CASE), "")
}

private fun splitTitle(title: String): Pair<String, String>? {
    val parts = title.split(Regex("\\s[-–—]{1,2}\\s"), limit = 2).map { it.trim() }
    if (parts.size < 2 || parts.any { it.isBlank() }) return null
    return parts[0] to parts[1]
}
