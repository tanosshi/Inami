package com.tanos.inami.data.impl

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.SongPagingRequest
import com.tanos.inami.data.MAX_QUEUE_SONGS
import com.tanos.inami.data.toSqlQuery
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SongWithMatchedLyrics
import com.tanos.inami.data.internal.LyricsSearchUtils
import com.tanos.inami.data.internal.buildLibrarySearchSql
import com.tanos.inami.data.internal.parseSearchQuery
import com.tanos.inami.data.internal.ArtistMerging
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.data.internal.toSongListItem
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.AlbumWithCountsRow
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.ArtistWithCountsRow
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.database.roomRawQuery
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.applyMinimalQuickFilter
import com.tanos.inami.data.metadata.SimpleLrcParser
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import com.tanos.inami.model.LibraryFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import com.tanos.inami.data.internal.AlbumMerging
import kotlinx.coroutines.flow.flow
import com.tanos.inami.data.DeviceDeleteRequests
import com.tanos.inami.data.RecyclingBinRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
internal class MusicRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val metadataCacheDao: MetadataCacheDao,
    private val genreDao: GenreDao,
    private val settingsRepository: SettingsRepository,
    private val recyclingBinRepository: RecyclingBinRepository,
    private val deviceDeleteRequests: DeviceDeleteRequests,
    @Dispatcher(InamiDispatcher.Default) private val defaultDispatcher: CoroutineDispatcher,
    @ApplicationScope applicationScope: CoroutineScope,
    private val folderIndex: LocalFolderIndex,
) : MusicRepository {
    override fun observeSongCount(): Flow<Int> = songDao.observeVisibleCount().distinctUntilChanged()

    override fun observeSongYears(): Flow<Map<Int, Int>> =
        songDao.observeYears().map { rows -> rows.associate { it.year to it.songs } }.distinctUntilChanged()

    override fun observeSongs(sortOrder: SortOrder): Flow<List<Song>> =
        songDao.observeAll()
            .map { rows ->
                val songs = rows.map { it.toSong() }
                when (sortOrder) {
                    SortOrder.TITLE_ASC -> songs
                    SortOrder.SHUFFLED -> songs.shuffled()
                    else -> songs.sortedWith(comparator(sortOrder))
                }
            }
            .flowOn(defaultDispatcher)

    override fun observeRecentlyAddedSongs(limit: Int): Flow<List<Song>> =
        songDao.observeRecentlyAdded(limit.coerceAtLeast(0))
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(defaultDispatcher)

    override fun observeSongs(songIds: List<Long>): Flow<List<Song>> {
        if (songIds.isEmpty()) return flowOf(emptyList())
        val orderedIds = songIds.distinct()
        return songDao.observeByIds(orderedIds)
            .map { rows ->
                val rowsById = rows.associateBy(SongEntity::id)
                orderedIds.mapNotNull { id -> rowsById[id]?.toSong() }
            }
            .flowOn(defaultDispatcher)
    }

    override fun pagedSongs(request: SongPagingRequest): Flow<PagingData<SongListItem>> =
        flow { emit(folderSongIds(request.folderId)) }.flatMapLatest { folderSongs ->
            Pager(
                config = PagingConfig(
                    pageSize = SONG_PAGE_SIZE,
                    prefetchDistance = SONG_PREFETCH_DISTANCE,
                    enablePlaceholders = true,
                    initialLoadSize = SONG_PAGE_SIZE * 2,
                ),
                pagingSourceFactory = { songDao.pagingSource(request.toSqlQuery(songIds = folderSongs)) },
            ).flow
        }.map { pagingData ->
            pagingData.map { row ->
                row.toSongListItem().let { item ->
                    item.applyMinimalQuickFilter(request.excludeUnknownArtist) ?: item
                }
            }
        }

    override suspend fun songIds(request: SongPagingRequest): List<Long> = withContext(defaultDispatcher) {
        songDao.rows(request.toSqlQuery(songIds = folderSongIds(request.folderId))).map { it.id }
    }

    override suspend fun queueSongs(request: SongPagingRequest): List<Song> =
        getSongs(songDao.rows(request.toSqlQuery(limit = MAX_QUEUE_SONGS, songIds = folderSongIds(request.folderId))).map { it.id })

    override fun pagedFolders(parentId: Long?): Flow<PagingData<LibraryFolder>> =
        folderIndex.snapshots.map { PagingData.from(it.tree.children(parentId)) }

    override fun observeFolder(folderId: Long): Flow<LibraryFolder?> = folderIndex.snapshots.map { it.tree.folder(folderId) }

    private suspend fun folderSongIds(folderId: Long?): List<Long>? =
        folderId?.let { id -> folderIndex.snapshots.first().songIds(id) }

    override suspend fun titlePosition(letter: Char): Int =
        songDao.titlePosition(letter.uppercaseChar().toString())

    override suspend fun getSongs(songIds: List<Long>): List<Song> =
        songsInOrder(songIds) { ids -> withStandIns(songDao.getByIds(ids)) }

    /** A song whose own file can't be opened plays from the copy that was kept for it. */
    private suspend fun withStandIns(rows: List<SongEntity>): List<SongEntity> {
        val keeperIds = rows.mapNotNull { row -> row.duplicateOfId.takeIf { row.isUnavailable } }
        if (keeperIds.isEmpty()) return rows
        val uris = songDao.getPlayableByIds(keeperIds.distinct()).associate { it.id to it.mediaUri }
        return rows.map { row -> uris[row.duplicateOfId]?.takeIf { row.isUnavailable }?.let { row.copy(mediaUri = it) } ?: row }
    }

    override suspend fun getPlayableSongs(songIds: List<Long>): List<Song> =
        songsInOrder(songIds, songDao::getPlayableByIds)

    private suspend fun songsInOrder(
        songIds: List<Long>,
        fetch: suspend (List<Long>) -> List<SongEntity>,
    ): List<Song> = withContext(defaultDispatcher) {
        if (songIds.isEmpty()) return@withContext emptyList()
        val rowsById = songIds.distinct()
            .chunked(SQLITE_BIND_LIMIT)
            .flatMap { ids -> fetch(ids) }
            .associateBy(SongEntity::id)
        songIds.mapNotNull { id -> rowsById[id]?.toSong() }
    }

    private val mergedAlbums: Flow<List<Album>> =
        combine(albumDao.observeAll(), artistDao.observeAll()) { rows, artists ->
            AlbumMerging.merge(
                albums = rows.map(AlbumWithCountsRow::toAlbum),
                artistSongCounts = artists.associate { it.name.trim().lowercase() to it.trackCount },
                artistIdsByName = artists.associate { it.name.trim().lowercase() to it.id },
            )
        }
            .flowOn(defaultDispatcher)
            .shareIn(applicationScope, SharingStarted.WhileSubscribed(MERGED_ALBUMS_STOP_TIMEOUT_MS), replay = 1)

    override fun observeAlbums(sortOrder: SortOrder): Flow<List<Album>> = mergedAlbums

    override fun observeRecentlyAddedAlbums(limit: Int): Flow<List<Album>> =
        combine(albumDao.observeRecentlyAdded(limit.coerceAtLeast(0)), mergedAlbums) { recent, merged ->
            val mergedById = HashMap<Long, Album>()
            merged.forEach { album -> album.mergedIds.forEach { id -> mergedById[id] = album } }
            recent.map { row -> mergedById[row.id] ?: row.toAlbum() }.distinctBy(Album::id)
        }
            .flowOn(defaultDispatcher)

    private val artistMergingEnabled: Flow<Boolean> = settingsRepository.observeSettings()
        .map { it.hideDuplicatesEnabled && it.duplicateRules.mergeArtists }
        .distinctUntilChanged()

    private val mergedArtists: Flow<List<Artist>> =
        combine(artistDao.observeAll(), artistMergingEnabled) { rows, merging ->
            val artists = rows.map(ArtistWithCountsRow::toArtist)
            if (merging) ArtistMerging.merge(artists) else artists
        }
            .flowOn(defaultDispatcher)
            .shareIn(applicationScope, SharingStarted.WhileSubscribed(MERGED_ALBUMS_STOP_TIMEOUT_MS), replay = 1)

    override fun observeArtists(sortOrder: SortOrder): Flow<List<Artist>> = mergedArtists

    override fun observeArtists(artistIds: List<Long>): Flow<List<Artist>> {
        if (artistIds.isEmpty()) return flowOf(emptyList())
        val orderedIds = artistIds.distinct()
        return artistMergingEnabled.flatMapLatest { merging ->
            if (merging) {
                mergedArtists.map { merged ->
                    orderedIds.mapNotNull { id -> ArtistMerging.canonical(id, merged) }.distinctBy(Artist::id)
                }
            } else {
                artistDao.observeByIds(orderedIds).map { rows ->
                    val rowsById = rows.associateBy(ArtistWithCountsRow::id)
                    orderedIds.mapNotNull { id -> rowsById[id]?.toArtist() }
                }
            }
        }
            .flowOn(defaultDispatcher)
    }

    override fun observeMostPopulatedArtists(limit: Int): Flow<List<Artist>> =
        artistMergingEnabled.flatMapLatest { merging ->
            if (merging) {
                mergedArtists.map { merged ->
                    merged.sortedWith(compareByDescending<Artist> { it.trackCount }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                        .take(limit.coerceAtLeast(0))
                }
            } else {
                artistDao.observeMostPopulated(limit.coerceAtLeast(0)).map { rows -> rows.map(ArtistWithCountsRow::toArtist) }
            }
        }
            .flowOn(defaultDispatcher)

    override fun observeGenres(): Flow<List<Genre>> =
        genreDao.observeAll()
            .map { rows ->
                rows.map { Genre(id = it.id, name = it.name, trackCount = it.trackCount) }
            }
            .flowOn(defaultDispatcher)

    override fun observeSong(songId: Long): Flow<Song?> =
        songDao.observeById(songId)
            .map { row -> row?.toSong() }
            .flowOn(defaultDispatcher)

    override fun observeAlbumTracks(albumId: Long): Flow<List<Song>> =
        mergedAlbums
            .map { merged -> AlbumMerging.memberIds(albumId, merged) }
            .distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.size == 1) songDao.observeByAlbum(ids.first()) else songDao.observeByAlbums(ids)
            }
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(defaultDispatcher)

    override fun observeArtistTracks(artistId: Long): Flow<List<Song>> =
        mergedArtists
            .map { merged -> ArtistMerging.memberIds(artistId, merged) }
            .distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.size == 1) songDao.observeByArtist(ids.first()) else songDao.observeByArtists(ids)
            }
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(defaultDispatcher)

    override fun observeGenreTracks(genreId: Long): Flow<List<Song>> =
        songDao.observeByGenre(genreId)
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(defaultDispatcher)

    override fun search(query: String): Flow<List<Song>> {
        val statement = buildLibrarySearchSql(parseSearchQuery(query)) ?: return flowOf(emptyList())
        return songDao.observeSearch(roomRawQuery(statement.sql, statement.args))
            .map { rows -> rows.map { it.toSong() } }
            .flowOn(defaultDispatcher)
    }

    override suspend fun getSong(songId: Long): Song? = withContext(defaultDispatcher) {
        songDao.getById(songId)?.toSong()
    }

    override suspend fun recycleSongs(songIds: List<Long>): Boolean {
        val binEnabled = settingsRepository.observeSettings().first().libraryDisplay.recycleBinEnabled
        return if (binEnabled) recyclingBinRepository.recycle(songIds) else deleteSongsFromDevice(songIds)
    }

    override suspend fun deleteSongsFromDevice(songIds: List<Long>): Boolean {
        deviceDeleteRequests.delete(songIds)
        return songIds.isNotEmpty()
    }
    override suspend fun sampleArtworkUri(): String? = songDao.randomArtworkUri()

    override suspend fun searchByLyrics(query: String): List<SongWithMatchedLyrics> = withContext(defaultDispatcher) {
        val terms = LyricsSearchUtils.queryTerms(query)
        if (terms.isEmpty()) return@withContext emptyList()

        val settings = settingsRepository.observeSettings().first()
        val indexed = if (settings.lyricsPreIndexEnabled) searchByLyricsIndexed(terms) else null
        val scanned = searchByLyricsFullScan(terms, skipSongIds = indexed?.coveredSongIds.orEmpty())
        (indexed?.matches.orEmpty() + scanned)
            .sortedWith(compareByDescending<RankedLyricsMatch> { it.quality }.thenByDescending { it.lineCount })
            .distinctBy { it.result.song.id }
            .take(LYRICS_SEARCH_LIMIT)
            .map { it.result }
    }

    private class RankedLyricsMatch(
        val result: SongWithMatchedLyrics,
        val quality: LyricsSearchUtils.MatchQuality,
        val lineCount: Int,
    )

    private class IndexedLyricsMatches(val matches: List<RankedLyricsMatch>, val coveredSongIds: Set<Long>)

    private fun rankedMatch(song: Song, lines: List<LyricsSearchUtils.LineMatch>): RankedLyricsMatch? {
        if (lines.isEmpty()) return null
        return RankedLyricsMatch(
            result = SongWithMatchedLyrics(song = song, matchedLyrics = lines.take(3).map { it.line }),
            quality = lines.first().quality,
            lineCount = lines.size,
        )
    }

    /**
     * The index holds whole words, so every term but the last (which may still be mid-typing) is
     * looked up exactly and each candidate line is re-checked by the matcher. A single-word query is
     * looked up exactly too, but its prefix matches only exist in the full scan, so nothing is
     * marked covered. Returns null when nothing is indexed yet.
     */
    private suspend fun searchByLyricsIndexed(terms: List<String>): IndexedLyricsMatches? {
        val processed = metadataCacheDao.getProcessedSongIds().toHashSet()
        if (processed.isEmpty()) return null
        val lookupWords = (if (terms.size > 1) terms.dropLast(1) else terms).filter { it.length >= 2 }.distinct()
        if (lookupWords.isEmpty()) return null

        val matches = metadataCacheDao.searchByWords(lookupWords)
            .groupBy { it.songId }
            .filterValues { entries -> lookupWords.all { word -> entries.any { it.word == word } } }
            .mapNotNull { (songId, entries) ->
                val ranked = entries.distinctBy { it.lineNumber }
                    .sortedBy { it.lineNumber }
                    .flatMap { LyricsSearchUtils.rankLines(listOf(it.lineText), terms) }
                    .distinctBy { it.line }
                    .sortedByDescending { it.quality }
                if (ranked.isEmpty()) return@mapNotNull null
                val song = songDao.getById(songId)?.toSong() ?: return@mapNotNull null
                rankedMatch(song, ranked)
            }
        return IndexedLyricsMatches(matches, coveredSongIds = if (terms.size > 1) processed else emptySet())
    }

    private suspend fun searchByLyricsFullScan(
        terms: List<String>,
        skipSongIds: Set<Long>,
    ): List<RankedLyricsMatch> = metadataCacheDao.getAllWithLyrics().mapNotNull { cached ->
        if (cached.song.id in skipSongIds) return@mapNotNull null
        currentCoroutineContext().ensureActive()
        val lines = LyricsSearchUtils.lyricLines(SimpleLrcParser.parse(cached.metadata.lyrics))
        rankedMatch(cached.song.toSong(), LyricsSearchUtils.rankLines(lines, terms))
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
        SortOrder.USUALLY_PLAYED_NOW,
        SortOrder.SKIP_RATE_ASC,
        SortOrder.SKIP_RATE_DESC,
        -> compareBy { it.title.lowercase() }
    }
}

private fun AlbumWithCountsRow.toAlbum(): Album = Album(
    id = id,
    name = name,
    artistId = artistId,
    artistName = artistName,
    year = year,
    artworkUri = artworkUri,
    trackCount = trackCount,
)

private fun ArtistWithCountsRow.toArtist(): Artist = Artist(
    id = id,
    name = name,
    albumCount = albumCount,
    trackCount = trackCount,
    imageUri = imageUri,
)

private const val SONG_PAGE_SIZE = 80
private const val LYRICS_SEARCH_LIMIT = 20
private const val SONG_PREFETCH_DISTANCE = 20

private const val SQLITE_BIND_LIMIT = 900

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

private const val MERGED_ALBUMS_STOP_TIMEOUT_MS = 5_000L
private const val UNKNOWN_ARTIST = "Unknown Artist"
private const val UNKNOWN_ALBUM = "Unknown Album"
