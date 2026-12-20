package com.tanos.inami.playback.freshmix

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.common.bestRecordingFor
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicMercyRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.RecommendationSeed
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class FreshMixSeedPicker @Inject constructor(
    private val playStats: PlayStatsRepository,
    @param:LocalBackend private val favorites: FavoritesRepository,
    @param:LocalBackend private val music: MusicRepository,
    private val streaming: StreamingRepository,
    private val mercy: MusicMercyRepository,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {

    suspend fun pick(
        recentArtists: Collection<String>,
        recentSongIds: Set<Long>,
        preferredArtist: String? = null,
    ): Song? = withContext(ioDispatcher) {
        val avoidArtists = recentArtists.mapTo(hashSetOf(), ::artistKey)
        val loved = buildList {
            addAll(revivals().take(MERCY_SEEDS))
            addAll(playStats.observeTopSongs(TOP_SONGS).first().map { it.songId })
            addAll(favorites.observeFavorites().first().shuffled().take(FAVOURITES))
        }.distinct()
        choose(music.getPlayableSongs(loved), avoidArtists, recentSongIds, preferredArtist = preferredArtist)
            ?: choose(
                music.observeRecentlyAddedSongs(RECENTLY_ADDED).first(),
                avoidArtists,
                recentSongIds,
                preferredArtist = preferredArtist,
            )
    }

    suspend fun suggestions(limit: Int): List<Song> = withContext(ioDispatcher) {
        val top = playStats.observeTopSongs(TOP_SONGS).first().map { it.songId }
        val loved = buildList {
            addAll(top.take(MERCY_SUGGESTION_OFFSET))
            addAll(revivals().take(MERCY_SEEDS))
            addAll(top.drop(MERCY_SUGGESTION_OFFSET))
            addAll(favorites.observeFavorites().first())
        }.distinct()
        music.getPlayableSongs(loved)
            .filter { it.source == SongSource.LOCAL }
            .distinctBy { artistKey(it.artist) to it.title.lowercase() }
            .take(limit)
    }

    suspend fun searchLibrary(query: String, limit: Int): List<Song> = withContext(ioDispatcher) {
        music.search(query).first().filter { it.source == SongSource.LOCAL }.take(limit)
    }

    private suspend fun revivals(): List<Long> = try {
        withTimeoutOrNull(MERCY_TIMEOUT_MS) { mercy.libraryRevivals() }.orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        emptyList()
    }

    /** The Song Radio seed for [song]: its YouTube match when one is found, title and artist otherwise. */
    suspend fun radioSeed(song: Song): RecommendationSeed =
        radioSeed(song.title, song.artist, song.album.takeIf { it.isNotBlank() }, song.id)

    suspend fun radioSeed(title: String, artist: String, album: String?, localSongId: Long?): RecommendationSeed {
        val match = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
            streaming.search("$artist $title", SEARCH_LIMIT)
                .mapNotNull { result ->
                    val youTube = (result as? InamiResult.Success<List<RemoteTrack>>)?.data?.filter(::isYouTube)
                    youTube?.bestRecordingFor(title, artist) ?: youTube?.firstOrNull()
                }
                .firstOrNull()
        }
        return RecommendationSeed(
            videoId = match?.let(::videoIdOf),
            title = title,
            artist = artist,
            album = album,
            sourceUrl = match?.sourceUrl,
            localSongId = localSongId,
        )
    }

    private fun videoIdOf(track: RemoteTrack): String? =
        track.youtubeInfo?.videoId ?: track.sourceId.takeIf(VIDEO_ID::matches)

    private fun isYouTube(track: RemoteTrack): Boolean =
        videoIdOf(track) != null || YOUTUBE_HOST.containsMatchIn(track.sourceUrl)

    companion object {
        private const val TOP_SONGS = 60
        private const val FAVOURITES = 60
        private const val RECENTLY_ADDED = 100
        private const val SHORTLIST = 12
        private const val MERCY_SEEDS = 3
        private const val MERCY_SUGGESTION_OFFSET = 3
        private const val MERCY_TIMEOUT_MS = 1_500L
        private const val SEARCH_LIMIT = 5
        private const val SEARCH_TIMEOUT_MS = 12_000L
        private val VIDEO_ID = Regex("""[A-Za-z0-9_-]{11}""")
        private val YOUTUBE_HOST = Regex("""(^|\.|//)(youtube\.com|youtu\.be)/""")
        private val ARTIST_SEPARATORS = Regex("""\s*(,|;|&|/|\bfeat\.?|\bft\.?|\bx\b)\s*""", RegexOption.IGNORE_CASE)

        internal fun artistKey(artist: String): String =
            ArtistCredit.leadOn(artist, ARTIST_SEPARATORS).lowercase()

        internal fun choose(
            candidates: List<Song>,
            avoidArtists: Set<String>,
            avoidSongIds: Set<Long>,
            random: Random = Random.Default,
            preferredArtist: String? = null,
        ): Song? {
            val preferred = preferredArtist?.let(::artistKey)?.takeIf(String::isNotEmpty)
            val fresh = candidates.filter { song ->
                song.source == SongSource.LOCAL &&
                    song.id !in avoidSongIds &&
                    artistKey(song.artist).let { it.isNotEmpty() && (it !in avoidArtists || it == preferred) }
            }
            val shortlist = fresh.take(SHORTLIST)
            if (preferred != null) {
                shortlist.filter { artistKey(it.artist) == preferred }.randomOrNull(random)?.let { return it }
            }
            return shortlist.randomOrNull(random)
        }
    }
}
