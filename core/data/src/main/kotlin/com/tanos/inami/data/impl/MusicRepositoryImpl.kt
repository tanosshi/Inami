package com.tanos.inami.data.impl

import androidx.sqlite.db.SimpleSQLiteQuery
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongWithMatchedLyrics
import com.tanos.inami.data.internal.LyricsSearchUtils
import com.tanos.inami.data.internal.SearchField
import com.tanos.inami.data.internal.matchesSearchField
import com.tanos.inami.data.internal.parseSearchQuery
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.SongListRow
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import com.tanos.inami.data.metadata.LrcParser
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class MusicRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val genreDao: GenreDao,
    private val settingsRepository: SettingsRepository,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    @ApplicationScope applicationScope: CoroutineScope,
) : MusicRepository {
    private val allSongs: Flow<List<SongEntity>> = songDao.observeAll().shareIn(
        scope = applicationScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        replay = 1,
    )

    override fun observeSongs(sortOrder: SortOrder): Flow<List<Song>> =
        allSongs
            .map { rows ->
                val songs = rows.map { it.toSong() }
                when (sortOrder) {
                    SortOrder.TITLE_ASC -> songs
                    SortOrder.SHUFFLED -> songs.shuffled()
                    else -> songs.sortedWith(comparator(sortOrder))
                }
            }
            .flowOn(defaultDispatcher)

    override fun observeSongWindow(sortOrder: SortOrder, limit: Int): Flow<List<SongListItem>> =
        songDao.observeVisibleWindow(songWindowQuery(sortOrder, limit))
            .map { rows -> rows.map(SongListRow::toSongListItem) }
            .flowOn(defaultDispatcher)

    override fun observeVisibleSongIds(): Flow<List<Long>> = songDao.observeVisibleIds()

    override suspend fun getSongs(songIds: List<Long>): List<Song> = withContext(defaultDispatcher) {
        if (songIds.isEmpty()) return@withContext emptyList()
        val rowsById = songIds.distinct()
            .chunked(SQLITE_BIND_LIMIT)
            .flatMap { ids -> songDao.getByIds(ids) }
            .associateBy(SongEntity::id)
        songIds.mapNotNull { id -> rowsById[id]?.toSong() }
    }

    override fun observeAlbums(sortOrder: SortOrder): Flow<List<Album>> =
        allSongs.map { rows ->
            rows.groupBy { it.album.albumKey() }
                .map { (key, tracks) ->
                    val name = tracks.displayAlbumName()
                    Album(
                        id = key.albumId(),
                        name = name,
                        artistId = null,
                        artistName = tracks.displayAlbumArtistName(),
                        year = tracks.firstOrNull { (it.year ?: 0) > 0 }?.year,
                        artworkUri = tracks.firstNotNullOfOrNull { it.artworkUri },
                        trackCount = tracks.size,
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.flowOn(defaultDispatcher)

    override fun observeArtists(sortOrder: SortOrder): Flow<List<Artist>> =
        combine(allSongs, metadataCacheDao.observeArtistImages()) { rows, enrichedImages ->
            val enrichedImageByArtist = enrichedImages
                .associate { it.artist.artistKey() to it.imageUrl }
            // Deterministic pool for artists with no image of their own: sorted so the
            // seeded pick is stable across DB emissions (no flicker).
            val libraryCovers = rows
                .mapNotNull { it.artworkUri?.takeIf(String::isNotBlank) }
                .distinct()
                .sorted()
            rows.groupBy { it.artist.artistKey() }
                .map { (key, tracks) ->
                    val name = tracks.displayArtistName()
                    Artist(
                        id = key.artistId(),
                        name = name,
                        albumCount = tracks.map { it.album.trim().lowercase() }.distinct().size,
                        trackCount = tracks.size,
                        imageUri = enrichedImageByArtist[key]
                            ?: tracks.firstNotNullOfOrNull { it.artworkUri }
                            ?: libraryCovers.takeIf { it.isNotEmpty() }
                                ?.let { it[key.hashCode().mod(it.size)] },
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.flowOn(defaultDispatcher)

    override fun observeGenres(): Flow<List<Genre>> =
        flow {
            metadataCacheDao.allGenres().forEach { cached ->
                genreDao.tagAll(cached.songId, cached.genres.split(','))
            }
            emitAll(
                genreDao.observeAll().map { rows ->
                    rows.map { Genre(id = it.id, name = it.name, trackCount = it.trackCount) }
                },
            )
        }.flowOn(defaultDispatcher)

    override fun observeSong(songId: Long): Flow<Song?> =
        songDao.observeById(songId)
            .map { row -> row?.toSong() }
            .flowOn(defaultDispatcher)

    override fun observeAlbumTracks(albumId: Long): Flow<List<Song>> =
        allSongs.map { rows ->
            rows.filter { it.album.albumKey().albumId() == albumId }
                .map { it.toSong() }
        }.flowOn(defaultDispatcher)

    override fun observeArtistTracks(artistId: Long): Flow<List<Song>> =
        allSongs.map { rows ->
            rows.filter { it.artist.artistKey().artistId() == artistId }
                .map { it.toSong() }
        }.flowOn(defaultDispatcher)

    override fun observeGenreTracks(genreId: Long): Flow<List<Song>> =
        songDao.observeByGenre(genreId)
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(defaultDispatcher)

    override fun search(query: String): Flow<List<Song>> {
        val parsed = parseSearchQuery(query)
        val queryTerms = parsed.text.searchTerms()
        if (queryTerms.isEmpty() && !parsed.hasFilters) return flowOf(emptyList())
        return allSongs.map { rows ->
            // Genres live in a join table — fetched once per search, only when filtered on.
            val genresBySong = if (SearchField.GENRE in parsed.filters) {
                genreDao.allSongGenres().groupBy({ it.songId }, { it.name })
            } else {
                emptyMap()
            }
            rows.filter { row ->
                parsed.filters.all { (field, value) ->
                    matchesSearchField(
                        field = field,
                        value = value,
                        title = row.title,
                        artist = row.artist,
                        album = row.album,
                        year = row.year,
                        genres = genresBySong[row.id].orEmpty(),
                    )
                } && (queryTerms.isEmpty() || row.matches(queryTerms))
            }.map { it.toSong() }
        }.flowOn(defaultDispatcher)
    }

    override suspend fun getSong(songId: Long): Song? = withContext(defaultDispatcher) {
        songDao.getById(songId)?.toSong()
    }

    override suspend fun searchByLyrics(query: String): List<SongWithMatchedLyrics> = withContext(defaultDispatcher) {
        if (query.isBlank()) return@withContext emptyList()

        val settings = settingsRepository.observeSettings().first()
        if (!settings.lyricsPreIndexEnabled) {
            return@withContext searchByLyricsFullScan(query)
        }

        val indexedResults = searchByLyricsIndexed(query)
        if (indexedResults.isEmpty()) {
            return@withContext searchByLyricsFullScan(query)
        }

        val indexedSongIds = indexedResults.map { it.song.id }.toSet()
        val fallbackResults = searchByLyricsFullScan(query)
            .filterNot { it.song.id in indexedSongIds }
        (indexedResults + fallbackResults).take(20)
    }

    private suspend fun searchByLyricsIndexed(query: String): List<SongWithMatchedLyrics> {
        val words = LyricsSearchUtils.tokenizeQuery(query)
        if (words.isEmpty()) return emptyList()

        val hits = metadataCacheDao.searchByWords(words)
        if (hits.isEmpty()) return emptyList()

        return hits.groupBy { it.songId }
            .mapNotNull { (songId, entries) ->
                val matchedLines = LyricsSearchUtils.collectIndexedLineMatches(entries, words)
                if (matchedLines.isEmpty()) return@mapNotNull null
                val song = songDao.getById(songId)?.toSong() ?: return@mapNotNull null
                SongWithMatchedLyrics(
                    song = song,
                    matchedLyrics = matchedLines.take(3),
                )
            }
            .take(20)
    }

    private suspend fun searchByLyricsFullScan(query: String): List<SongWithMatchedLyrics> {
        val cachedLyrics = metadataCacheDao.getAllWithLyrics()
        val results = mutableListOf<SongWithMatchedLyrics>()

        for (cached in cachedLyrics) {
            val lyrics = LrcParser.parse(cached.lyrics)
            val matchedLines = LyricsSearchUtils.findMatchingLines(lyrics, query)

            if (matchedLines.isNotEmpty()) {
                results.add(SongWithMatchedLyrics(cached.song.toSong(), matchedLines.take(3)))
            }
        }

        return results.take(20)
    }

    private fun comparator(sortOrder: SortOrder): Comparator<Song> = when (sortOrder) {
        SortOrder.TITLE_ASC -> compareBy { it.title.lowercase() }
        SortOrder.TITLE_DESC -> compareByDescending { it.title.lowercase() }
        SortOrder.ARTIST_ASC -> compareBy { it.artist.lowercase() }
        SortOrder.ARTIST_DESC -> compareByDescending { it.artist.lowercase() }
        SortOrder.ALBUM_ASC -> compareBy { it.album.lowercase() }
        SortOrder.ALBUM_DESC -> compareByDescending { it.album.lowercase() }
        SortOrder.YEAR_ASC -> compareBy { it.year }
        SortOrder.YEAR_DESC -> compareByDescending { it.year }
        SortOrder.DURATION_ASC -> compareBy { it.durationMs }
        SortOrder.DURATION_DESC -> compareByDescending { it.durationMs }
        SortOrder.TRACK_NUMBER_ASC -> compareBy { it.trackNumber }
        SortOrder.TRACK_NUMBER_DESC -> compareByDescending { it.trackNumber }
        SortOrder.FILE_SIZE_ASC -> compareBy { it.sizeBytes }
        SortOrder.FILE_SIZE_DESC -> compareByDescending { it.sizeBytes }
        SortOrder.DATE_ADDED_ASC -> compareBy { it.dateAddedSec }
        SortOrder.DATE_ADDED_DESC -> compareByDescending { it.dateAddedSec }
        SortOrder.PLAY_COUNT_ASC,
        SortOrder.PLAY_COUNT_DESC,
        SortOrder.LAST_PLAYED_ASC,
        SortOrder.LAST_PLAYED_DESC,
        SortOrder.SHUFFLED,
        -> compareBy { it.title.lowercase() }
    }
}

private fun songWindowQuery(sortOrder: SortOrder, limit: Int): SimpleSQLiteQuery =
    SimpleSQLiteQuery(
        """
        SELECT id, title, artist, album, durationMs, artworkUri
        FROM songs
        WHERE isDeleted = 0 AND isUnavailable = 0
        ORDER BY ${sortOrder.songWindowOrderBy()}
        LIMIT ?
        """.trimIndent(),
        arrayOf(limit.coerceAtLeast(1)),
    )

private fun SortOrder.songWindowOrderBy(): String = when (this) {
    SortOrder.TITLE_ASC -> "sortTitle ASC, id ASC"
    SortOrder.TITLE_DESC -> "sortTitle DESC, id DESC"
    SortOrder.ARTIST_ASC -> "artist COLLATE NOCASE ASC, sortTitle ASC, id ASC"
    SortOrder.ARTIST_DESC -> "artist COLLATE NOCASE DESC, sortTitle DESC, id DESC"
    SortOrder.ALBUM_ASC -> "album COLLATE NOCASE ASC, sortTitle ASC, id ASC"
    SortOrder.ALBUM_DESC -> "album COLLATE NOCASE DESC, sortTitle DESC, id DESC"
    SortOrder.DATE_ADDED_DESC -> "dateAddedSec DESC, id DESC"
    SortOrder.DATE_ADDED_ASC -> "dateAddedSec ASC, id ASC"
    SortOrder.YEAR_DESC -> "year DESC, sortTitle ASC, id ASC"
    SortOrder.YEAR_ASC -> "year ASC, sortTitle ASC, id ASC"
    SortOrder.DURATION_ASC -> "durationMs ASC, sortTitle ASC, id ASC"
    SortOrder.DURATION_DESC -> "durationMs DESC, sortTitle ASC, id ASC"
    SortOrder.TRACK_NUMBER_ASC -> "trackNumber ASC, sortTitle ASC, id ASC"
    SortOrder.TRACK_NUMBER_DESC -> "trackNumber DESC, sortTitle ASC, id ASC"
    SortOrder.FILE_SIZE_ASC -> "sizeBytes ASC, sortTitle ASC, id ASC"
    SortOrder.FILE_SIZE_DESC -> "sizeBytes DESC, sortTitle ASC, id ASC"
    SortOrder.PLAY_COUNT_ASC -> "(SELECT COUNT(*) FROM play_events WHERE play_events.songId = songs.id) ASC, sortTitle ASC"
    SortOrder.PLAY_COUNT_DESC -> "(SELECT COUNT(*) FROM play_events WHERE play_events.songId = songs.id) DESC, sortTitle ASC"
    SortOrder.LAST_PLAYED_ASC -> "(SELECT MAX(playedAtSec) FROM play_events WHERE play_events.songId = songs.id) ASC, sortTitle ASC"
    SortOrder.LAST_PLAYED_DESC -> "(SELECT MAX(playedAtSec) FROM play_events WHERE play_events.songId = songs.id) DESC, sortTitle ASC"
    SortOrder.SHUFFLED -> "RANDOM()"
}

private fun SongListRow.toSongListItem(): SongListItem = SongListItem(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = artworkUri,
)

private const val SQLITE_BIND_LIMIT = 900

private fun String.searchTerms(): List<String> =
    trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)

private fun SongEntity.matches(queryTerms: List<String>): Boolean =
    matchesSongQuery(title, artist, album, queryTerms)

private fun matchesSongQuery(
    title: String,
    artist: String,
    album: String,
    queryTerms: List<String>,
): Boolean {
    val searchableText = "$title $artist $album".lowercase()
    return queryTerms.all(searchableText::contains)
}

internal fun matchesSongQuery(title: String, artist: String, album: String, query: String): Boolean {
    val queryTerms = query.searchTerms()
    return queryTerms.isNotEmpty() && matchesSongQuery(title, artist, album, queryTerms)
}

internal fun String.artistKey(): String =
    trim().lowercase().ifBlank { UNKNOWN_ARTIST.lowercase() }

internal fun String.artistId(): Long = hashCode().toLong()

internal fun List<SongEntity>.displayArtistName(): String =
    firstNotNullOfOrNull { it.artist.trim().takeIf(String::isNotBlank) } ?: UNKNOWN_ARTIST

internal fun String.albumKey(): String =
    trim().lowercase().ifBlank { UNKNOWN_ALBUM.lowercase() }

internal fun String.albumId(): Long = hashCode().toLong()

internal fun List<SongEntity>.displayAlbumName(): String =
    firstNotNullOfOrNull { it.album.trim().takeIf(String::isNotBlank) } ?: UNKNOWN_ALBUM

internal fun List<SongEntity>.displayAlbumArtistName(): String =
    firstNotNullOfOrNull { it.artist.trim().takeIf(String::isNotBlank) }.orEmpty()

private const val UNKNOWN_ARTIST = "Unknown Artist"
private const val UNKNOWN_ALBUM = "Unknown Album"
