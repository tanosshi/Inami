package com.tanos.inami.data

import androidx.paging.PagingData

import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Genre
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongListItem
import com.tanos.inami.model.SortOrder
import kotlinx.coroutines.flow.Flow

interface MusicRepository {
    fun observeSongs(sortOrder: SortOrder = SortOrder.TITLE_ASC): Flow<List<Song>>

    fun observeRecentlyAddedSongs(limit: Int): Flow<List<Song>>

    fun observeSongs(songIds: List<Long>): Flow<List<Song>>

    fun pagedSongs(request: SongPagingRequest): Flow<PagingData<SongListItem>>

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

    suspend fun getSong(songId: Long): Song?

    suspend fun getSongs(songIds: List<Long>): List<Song>

    suspend fun recycleSongs(songIds: List<Long>): Boolean

    suspend fun deleteSongsFromDevice(songIds: List<Long>): Boolean = false
}

data class SongWithMatchedLyrics(
    val song: Song,
    val matchedLyrics: List<String>,
)
