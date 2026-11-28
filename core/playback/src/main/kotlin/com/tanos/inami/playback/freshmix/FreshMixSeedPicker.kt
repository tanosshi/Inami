package com.tanos.inami.playback.freshmix

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.FavoritesRepository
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Finds a song the user already likes, by an artist they weren't just tired of, to start a fresh
 * Song Radio from.
 */
class FreshMixSeedPicker @Inject constructor(
    private val playStats: PlayStatsRepository,
    @param:LocalBackend private val favorites: FavoritesRepository,
    @param:LocalBackend private val music: MusicRepository,
    private val streaming: StreamingRepository,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {

    suspend fun pick(
        recentArtists: Collection<String>,
        recentSongIds: Set<Long>,
        preferredArtist: String? = null,
    ): Song? = withContext(ioDispatcher) {
        val avoidArtists = recentArtists.mapTo(hashSetOf(), ::artistKey)
        val loved = buildList {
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

    /** Most played and favourite library songs, most loved first, for the user to start a mix from. */
    suspend fun suggestions(limit: Int): List<Song> = withContext(ioDispatcher) {
        val loved = buildList {
            addAll(playStats.observeTopSongs(TOP_SONGS).first().map { it.songId })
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

    /** The Song Radio seed for [song]: its YouTube match when one is found, title and artist otherwise. */
    suspend fun radioSeed(song: Song): RecommendationSeed =
        radioSeed(song.title, song.artist, song.album.takeIf { it.isNotBlank() }, song.id)

    suspend fun radioSeed(title: String, artist: String, album: String?, localSongId: Long?): RecommendationSeed {
        val match = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
            // Search emits once per backend; SoundCloud or Soulseek can answer before YouTube does.
            streaming.search("$artist $title", SEARCH_LIMIT)
                .mapNotNull { (it as? InamiResult.Success<List<RemoteTrack>>)?.data?.firstOrNull(::isYouTube) }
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
        private const val SEARCH_LIMIT = 5
        private const val SEARCH_TIMEOUT_MS = 12_000L
        private val VIDEO_ID = Regex("""[A-Za-z0-9_-]{11}""")
        private val YOUTUBE_HOST = Regex("""(^|\.|//)(youtube\.com|youtu\.be)/""")
        private val ARTIST_SEPARATORS = Regex("""\s*(,|;|&|/|\bfeat\.?|\bft\.?|\bx\b)\s*""", RegexOption.IGNORE_CASE)

        internal fun artistKey(artist: String): String =
            ArtistCredit.leadOn(artist, ARTIST_SEPARATORS).lowercase()

        /**
         * Keeps the order it is given (most loved first) and picks at random from the best few. An artist the user
         * has been looping is allowed back in and preferred: repeats are an affinity signal, not boredom.
         */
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
