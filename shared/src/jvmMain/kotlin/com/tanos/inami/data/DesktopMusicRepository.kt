package com.tanos.inami.data

import androidx.paging.PagingData
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.map
import com.tanos.inami.data.internal.toSongListItem
import com.tanos.inami.database.SongListRow
import com.tanos.inami.model.LibraryFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.AlbumWithCountsRow
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.ArtistWithCountsRow
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.GenreWithCountRow
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopMusicRepository(
    private val songDao: SongDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val genreDao: GenreDao,
    private val metadataCacheDao: com.tanos.inami.database.MetadataCacheDao? = null,
    private val onSongsRemoved: (Set<Long>) -> Unit = {},
) : MusicRepository {

    override fun observeSongs(sortOrder: SortOrder): Flow<List<Song>> =
        songDao.observeAll().map { rows -> rows.map(SongEntity::toSong).sortedSongs(sortOrder) }

    override fun observeRecentlyAddedSongs(limit: Int): Flow<List<Song>> =
        songDao.observeRecentlyAdded(limit).map { rows -> rows.map(SongEntity::toSong) }

    override fun observeSongs(songIds: List<Long>): Flow<List<Song>> =
        if (songIds.isEmpty()) flowOf(emptyList()) else songDao.observeByIds(songIds).map { it.map(SongEntity::toSong) }

    /** Folder tree of the library, rebuilt when songs change; shared by the browser and folder song lists. */
    private val folders: Flow<LocalFolderTree> by lazy {
        songDao.observeFolderCounts().map(LocalFolderTree::build).flowOn(Dispatchers.Default)
    }

    override fun pagedSongs(request: SongPagingRequest): Flow<PagingData<SongListItem>> =
        flow { emit(folderUri(request.folderId)) }.flatMapLatest { folder ->
            Pager(PagingConfig(pageSize = PAGE_SIZE, prefetchDistance = PAGE_SIZE / 4, enablePlaceholders = true,
                initialLoadSize = PAGE_SIZE * 2)) {
                songDao.pagingSource(request.toSqlQuery(folderUri = folder))
            }.flow
        }.map { page -> page.map(SongListRow::toSongListItem) }

    override suspend fun queueSongs(request: SongPagingRequest): List<Song> {
        val rows = songDao.rows(request.toSqlQuery(folderUri = folderUri(request.folderId), limit = MAX_QUEUE_SONGS))
        return getSongs(rows.map { it.id })
    }

    override fun pagedFolders(parentId: Long?): Flow<PagingData<LibraryFolder>> =
        folders.map { tree -> PagingData.from(tree.children(parentId)) }

    override fun observeFolder(folderId: Long): Flow<LibraryFolder?> = folders.map { it.folder(folderId) }

    /** A folder that no longer exists matches no songs rather than every song. */
    private suspend fun folderUri(folderId: Long?): String? =
        folderId?.let { folders.first().uri(it) ?: MISSING_FOLDER }

    override suspend fun titlePosition(letter: Char): Int = songDao.titlePosition(letter.uppercaseChar().toString())

    override fun observeAlbums(sortOrder: SortOrder): Flow<List<Album>> =
        albumDao.observeAll().map { rows -> rows.map(AlbumWithCountsRow::toAlbum).sortedAlbums(sortOrder) }

    override fun observeRecentlyAddedAlbums(limit: Int): Flow<List<Album>> =
        albumDao.observeRecentlyAdded(limit).map { rows -> rows.map(AlbumWithCountsRow::toAlbum) }

    override fun observeArtists(sortOrder: SortOrder): Flow<List<Artist>> =
        artistDao.observeAll().map { rows -> rows.map(ArtistWithCountsRow::toArtist).sortedArtists(sortOrder) }

    override fun observeArtists(artistIds: List<Long>): Flow<List<Artist>> =
        if (artistIds.isEmpty()) flowOf(emptyList()) else artistDao.observeByIds(artistIds).map { it.map(ArtistWithCountsRow::toArtist) }

    override fun observeMostPopulatedArtists(limit: Int): Flow<List<Artist>> =
        artistDao.observeMostPopulated(limit).map { rows -> rows.map(ArtistWithCountsRow::toArtist) }

    override fun observeGenres(): Flow<List<Genre>> =
        genreDao.observeAll().map { rows -> rows.map(GenreWithCountRow::toGenre) }

    override fun observeSong(songId: Long): Flow<Song?> = songDao.observeById(songId).map { it?.toSong() }

    override fun observeAlbumTracks(albumId: Long): Flow<List<Song>> =
        songDao.observeByAlbum(albumId).map { rows -> rows.map(SongEntity::toSong) }

    override fun observeArtistTracks(artistId: Long): Flow<List<Song>> =
        songDao.observeByArtist(artistId).map { rows -> rows.map(SongEntity::toSong) }

    override fun observeGenreTracks(genreId: Long): Flow<List<Song>> =
        songDao.observeByGenre(genreId).map { rows -> rows.map(SongEntity::toSong) }

    override fun search(query: String): Flow<List<Song>> {
        val (language, remainder) = extractLanguageFilter(query)
        val match = remainder.trim().split(Regex("\\s+")).filter(String::isNotBlank).joinToString(" ") { "$it*" }
        if (match.isBlank() && language == null) return flowOf(emptyList())
        if (match.isBlank() && language != null) {
            return kotlinx.coroutines.flow.flow {
                val ids = metadataCacheDao?.getSongIdsByLyricLanguage(language).orEmpty()
                emit(if (ids.isEmpty()) emptyList() else songDao.getByIds(ids).map(SongEntity::toSong))
            }
        }
        return songDao.search(match).map { rows ->
            val songs = rows.map(SongEntity::toSong)
            if (language == null || metadataCacheDao == null) {
                songs
            } else {
                val ids = metadataCacheDao.getSongIdsByLyricLanguage(language).toSet()
                songs.filter { it.id in ids }
            }
        }
    }

    override suspend fun searchByLyrics(query: String): List<SongWithMatchedLyrics> = emptyList()

    override suspend fun getSong(songId: Long): Song? = songDao.getById(songId)?.toSong()

    /** Keeps the requested order and stays under SQLite's bind limit for long queues. */
    override suspend fun getSongs(songIds: List<Long>): List<Song> {
        if (songIds.isEmpty()) return emptyList()
        val byId = songIds.distinct().chunked(SQL_BIND_LIMIT).flatMap { songDao.getByIds(it) }.associateBy(SongEntity::id)
        return songIds.mapNotNull { byId[it]?.toSong() }
    }

    override suspend fun recycleSongs(songIds: List<Long>): Boolean {
        if (songIds.isEmpty()) return false
        songDao.recycle(songIds, Clock.System.now().epochSeconds)
        onSongsRemoved(songIds.toSet())
        return true
    }
}

private fun SongEntity.toSong() = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    trackNumber = trackNumber ?: 0,
    year = year ?: 0,
    artworkUri = artworkUri,
    sourceUri = mediaUri,
    source = if (mediaUri.isOnlineMediaUri()) SongSource.STREAM else SongSource.LOCAL,
    streamSourceUrl = mediaUri.takeIf(String::isOnlineMediaUri),
    trackGainDb = trackGainDb,
    albumGainDb = albumGainDb,
    mimeType = mimeType.takeIf(String::isNotBlank),
    sizeBytes = sizeBytes,
    bitrate = bitrate,
    sampleRate = sampleRate,
    discNumber = discNumber ?: 0,
    dateAddedSec = dateAddedSec,
)

private fun Song.toListItem() = SongListItem(
    id, title, artist, album, durationMs, artworkUri, year, trackNumber, sizeBytes, dateAddedSec,
)

private fun AlbumWithCountsRow.toAlbum() = Album(id, name, artistId, artistName, year, artworkUri, trackCount)

private fun ArtistWithCountsRow.toArtist() = Artist(id, name, mbid, country, albumCount, trackCount, imageUri)

private fun GenreWithCountRow.toGenre() = Genre(id, name, trackCount)

/** Pulls `language:Russian` / `lang:ru` out of a desktop search string. */
private fun extractLanguageFilter(query: String): Pair<String?, String> {
    val regex = Regex("""(?i)\b(?:language|lang|lyricslang)\s*:\s*("([^"]+)"|(\S+))""")
    val match = regex.find(query) ?: return null to query
    val raw = match.groupValues[2].ifBlank { match.groupValues[3] }.trim()
    val code = DESKTOP_LANGUAGE_NAMES[raw.lowercase()] ?: raw.lowercase().takeIf { it.length == 2 }
    val remainder = query.replace(match.value, " ").replace(Regex("\\s+"), " ").trim()
    return code to remainder
}

private val DESKTOP_LANGUAGE_NAMES = mapOf(
    "en" to "en", "english" to "en",
    "es" to "es", "spanish" to "es",
    "ru" to "ru", "russian" to "ru",
    "ja" to "ja", "japanese" to "ja",
    "ko" to "ko", "korean" to "ko",
    "de" to "de", "german" to "de",
    "fr" to "fr", "french" to "fr",
    "it" to "it", "italian" to "it",
    "pt" to "pt", "portuguese" to "pt",
    "tr" to "tr", "turkish" to "tr",
    "nl" to "nl", "dutch" to "nl",
    "zh" to "zh", "chinese" to "zh",
    "el" to "el", "greek" to "el",
    "th" to "th", "thai" to "th",
    "he" to "he", "hebrew" to "he",
    "ar" to "ar", "arabic" to "ar",
    "hi" to "hi", "hindi" to "hi",
)

private fun List<Song>.sortedSongs(order: SortOrder): List<Song> = when (order) {
    SortOrder.TITLE_ASC -> sortedBy { it.title.lowercase() }
    SortOrder.TITLE_DESC -> sortedByDescending { it.title.lowercase() }
    SortOrder.ARTIST_ASC -> sortedBy { it.artist.lowercase() }
    SortOrder.ARTIST_DESC -> sortedByDescending { it.artist.lowercase() }
    SortOrder.ALBUM_ASC -> sortedBy { it.album.lowercase() }
    SortOrder.ALBUM_DESC -> sortedByDescending { it.album.lowercase() }
    SortOrder.YEAR_ASC -> sortedBy(Song::year)
    SortOrder.YEAR_DESC -> sortedByDescending(Song::year)
    SortOrder.DURATION_ASC -> sortedBy(Song::durationMs)
    SortOrder.DURATION_DESC -> sortedByDescending(Song::durationMs)
    SortOrder.TRACK_NUMBER_ASC -> sortedBy(Song::trackNumber)
    SortOrder.TRACK_NUMBER_DESC -> sortedByDescending(Song::trackNumber)
    SortOrder.FILE_SIZE_ASC -> sortedBy(Song::sizeBytes)
    SortOrder.FILE_SIZE_DESC -> sortedByDescending(Song::sizeBytes)
    SortOrder.DATE_ADDED_ASC -> sortedBy(Song::dateAddedSec)
    SortOrder.DATE_ADDED_DESC -> sortedByDescending(Song::dateAddedSec)
    SortOrder.SHUFFLED -> shuffled()
    else -> this
}

private fun List<Album>.sortedAlbums(order: SortOrder): List<Album> = when (order) {
    SortOrder.TITLE_DESC, SortOrder.ALBUM_DESC -> sortedByDescending { it.name.lowercase() }
    SortOrder.ARTIST_ASC -> sortedBy { it.artistName.lowercase() }
    SortOrder.ARTIST_DESC -> sortedByDescending { it.artistName.lowercase() }
    SortOrder.YEAR_ASC -> sortedBy { it.year ?: 0 }
    SortOrder.YEAR_DESC -> sortedByDescending { it.year ?: 0 }
    SortOrder.SHUFFLED -> shuffled()
    else -> sortedBy { it.name.lowercase() }
}

private fun List<Artist>.sortedArtists(order: SortOrder): List<Artist> = when (order) {
    SortOrder.TITLE_DESC, SortOrder.ARTIST_DESC -> sortedByDescending { it.name.lowercase() }
    SortOrder.SHUFFLED -> shuffled()
    else -> sortedBy { it.name.lowercase() }
}

private const val PAGE_SIZE = 80
private const val SQL_BIND_LIMIT = 900
private const val MISSING_FOLDER = "\u0000missing/"
