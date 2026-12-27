package com.tanos.inami.data

import androidx.paging.PagingData

import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import com.tanos.inami.model.LibraryFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

interface MusicRepository {
    fun observeSongs(sortOrder: SortOrder = SortOrder.TITLE_ASC): Flow<List<Song>>

    fun observeRecentlyAddedSongs(limit: Int): Flow<List<Song>>

    fun observeSongCount(): Flow<Int> = observeSongs().map { it.size }

    /** How many songs came out in each year; 0 stands for songs without one. */
    fun observeSongYears(): Flow<Map<Int, Int>> =
        observeSongs().map { songs -> songs.groupingBy(Song::year).eachCount() }

    fun observeSongs(songIds: List<Long>): Flow<List<Song>>

    fun pagedSongs(request: SongPagingRequest): Flow<PagingData<SongListItem>>

    /**
     * What [pagedSongs] shows for [request], as a play queue in the same order, bounded to
     * [MAX_QUEUE_SONGS]. Screens build queues with this instead of holding the whole list.
     */
    suspend fun queueSongs(request: SongPagingRequest): List<Song> =
        observeSongs(request.sortOrder).first().take(MAX_QUEUE_SONGS)

    suspend fun songIds(request: SongPagingRequest): List<Long> = queueSongs(request).map(Song::id)

    fun pagedFolders(parentId: Long?): Flow<PagingData<LibraryFolder>> = flowOf(PagingData.empty())

    fun observeFolder(folderId: Long): Flow<LibraryFolder?> = flowOf(null)

    suspend fun titlePosition(letter: Char): Int = 0

    fun observeAlbums(sortOrder: SortOrder = SortOrder.TITLE_ASC): Flow<List<Album>>

    fun observeRecentlyAddedAlbums(limit: Int): Flow<List<Album>>

    fun observeArtists(sortOrder: SortOrder = SortOrder.TITLE_ASC): Flow<List<Artist>>

    fun observeArtists(artistIds: List<Long>): Flow<List<Artist>>

    fun observeMostPopulatedArtists(limit: Int): Flow<List<Artist>>

    fun observeGenres(): Flow<List<Genre>>

    fun observeSong(songId: Long): Flow<Song?>

    fun observeAlbumTracks(albumId: Long): Flow<List<Song>>

    fun observeArtistTracks(artistId: Long): Flow<List<Song>>

    fun observeGenreTracks(genreId: Long): Flow<List<Song>>

    fun search(query: String): Flow<List<Song>>

    suspend fun searchByLyrics(query: String): List<SongWithMatchedLyrics>

    suspend fun sampleArtworkUri(): String? = null

    suspend fun getSong(songId: Long): Song?

    suspend fun getSongs(songIds: List<Long>): List<Song>

    suspend fun getPlayableSongs(songIds: List<Long>): List<Song> = getSongs(songIds)

    suspend fun recycleSongs(songIds: List<Long>): Boolean

    suspend fun deleteSongsFromDevice(songIds: List<Long>): Boolean = false
}

data class SongWithMatchedLyrics(
    val song: Song,
    val matchedLyrics: List<String>,
)

const val MAX_QUEUE_SONGS = 10_000
