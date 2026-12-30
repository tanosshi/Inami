package com.tanos.inami.feature.shell

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.countOf
import com.tanos.inami.common.userMessage
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class ArtistAlbumUi(
    val album: Album,
    /** Null for songs without an album in the library: there is no album page to open. */
    val albumId: Long?,
    val release: ArtistReleaseUi,
)

data class ArtistLibraryUiState(
    val loaded: Boolean = false,
    val artist: Artist? = null,
    /** In the order the list shows them. */
    val songs: List<Song> = emptyList(),
    val albums: List<ArtistAlbumUi> = emptyList(),
    val rows: List<ArtistMusicRow> = emptyList(),
    val sort: ArtistMusicSort = ArtistMusicSort.NEWEST,
    val durationMs: Long = 0L,
    val playlists: List<Playlist> = emptyList(),
    val allFavorite: Boolean = false,
    val message: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArtistLibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val favoritesRepository: FavoritesRepository,
    @param:Dispatcher(InamiDispatcher.Default) private val computation: CoroutineDispatcher,
) : ViewModel() {
    private val artistId = MutableStateFlow<Long?>(null)
    private val sort = MutableStateFlow(ArtistMusicSort.NEWEST)
    private val message = MutableStateFlow<String?>(null)
    private val playlistsRequested = MutableStateFlow(false)

    val uiState: StateFlow<ArtistLibraryUiState> = artistId
        .filterNotNull()
        .flatMapLatest { id ->
            val music = combine(musicRepository.observeArtistTracks(id), sort) { songs, order ->
                artistLibraryPage(songs, id, order)
            }.flowOn(computation)
            combine(
                music,
                musicRepository.observeArtists(listOf(id)).map { it.firstOrNull() },
                playlistsRequested.flatMapLatest { requested ->
                    if (requested) playlistRepository.observePlaylists() else flowOf(emptyList())
                },
                favoritesRepository.observeFavorites(),
                message,
            ) { page, artist, playlists, favoriteIds, currentMessage ->
                page.copy(
                    artist = artist,
                    playlists = playlists.filterNot(Playlist::isSmart),
                    allFavorite = page.songs.isNotEmpty() && page.songs.all { it.id in favoriteIds },
                    message = currentMessage,
                )
            }.flowOn(computation)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ArtistLibraryUiState(),
        )

    fun load(id: Long) {
        if (artistId.value != id) {
            artistId.value = id
            message.value = null
        }
    }

    fun setSort(order: ArtistMusicSort) {
        sort.value = order
    }

    fun toggleAllFavorites() {
        val state = uiState.value
        if (state.songs.isEmpty()) return
        viewModelScope.launch {
            val favorite = !state.allFavorite
            runCatching { favoritesRepository.setFavorites(state.songs.map(Song::id), favorite) }
                .onSuccess {
                    message.value = if (favorite) "Added all songs to favourites" else "Removed all songs from favourites"
                }
                .onFailure { message.value = it.userMessage ?: "Couldn't change favourites" }
        }
    }

    fun addAllToPlaylists(playlistIds: List<Long>) {
        val songIds = uiState.value.songs.map(Song::id)
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            runCatching { playlistIds.forEach { playlistRepository.addToPlaylist(it, songIds) } }
                .onSuccess { message.value = "Added ${countOf(songIds.size, "song")} to ${countOf(playlistIds.size, "playlist")}" }
                .onFailure { message.value = it.userMessage ?: "Couldn't add songs to playlist" }
        }
    }

    fun showPlaylistPicker() {
        playlistsRequested.value = true
    }

    fun hidePlaylistPicker() {
        playlistsRequested.value = false
    }

    fun removeAllFromLibrary() {
        val songIds = uiState.value.songs.map(Song::id)
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            // Through the library being shown: another device's songs go to its recycle bin, never this phone's.
            runCatching { musicRepository.recycleSongs(songIds) }
                .onSuccess { moved -> message.value = if (moved) "Removed ${countOf(songIds.size, "song")} from your library" else "Couldn't remove songs from library" }
                .onFailure { message.value = com.tanos.inami.app.actionFailureText(it, it.userMessage ?: "Couldn't remove songs from library") }
        }
    }

    fun consumeMessage() {
        message.update { null }
    }
}

/** An artist's library songs grouped by album. Songs without an album tag stay together at the end of their sort. */
internal fun artistLibraryPage(songs: List<Song>, artistId: Long, sort: ArtistMusicSort): ArtistLibraryUiState {
    val byKey = songs.groupBy { song -> song.album.trim().lowercase(Locale.ROOT).takeUnless { it in UNKNOWN_TAGS }.orEmpty() }
        .mapValues { (_, albumSongs) -> albumSongs.sortedWith(AlbumOrder) }
    val albums = byKey.map { (key, albumSongs) -> albumSongs.toArtistAlbum(key, artistId) }
        .sortedBy { it.release.title.lowercase(Locale.ROOT) }
        .associateBy { it.release.key }
    val releases = albums.values.map(ArtistAlbumUi::release).inListOrder(sort)
    return ArtistLibraryUiState(
        loaded = true,
        songs = releases.flatMap { byKey.getValue(it.key) },
        albums = releases.map { albums.getValue(it.key) },
        rows = artistMusicRows(releases),
        sort = sort,
        durationMs = songs.sumOf(Song::durationMs),
    )
}

private fun List<Song>.toArtistAlbum(key: String, artistId: Long): ArtistAlbumUi {
    val albumId = mapNotNull(Song::albumId).groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val name = if (key.isEmpty()) "Unknown album" else first().album.trim()
    val year = firstOrNull { it.year > 0 }?.year
    val artwork = firstNotNullOfOrNull(Song::artworkUri)
    val manyDiscs = distinctBy(Song::discNumber).size > 1
    return ArtistAlbumUi(
        album = Album(
            id = albumId ?: key.hashCode().toLong(),
            name = name,
            artistId = artistId,
            artistName = first().artist,
            year = year,
            artworkUri = artwork,
            trackCount = size,
        ),
        albumId = albumId.takeIf { key.isNotEmpty() },
        release = ArtistReleaseUi(
            key = key,
            title = name,
            year = year,
            artwork = artwork,
            songs = map { song ->
                ArtistSongUi(
                    key = song.id.toString(),
                    mediaKey = song.id.toString(),
                    title = song.title,
                    number = song.trackNumber.coerceAtLeast(0),
                    detail = listOfNotNull(
                        "Disc ${song.discNumber}".takeIf { manyDiscs && song.discNumber > 0 },
                        songClock(song.durationMs).takeIf { song.durationMs > 0L },
                        song.bitrate?.takeIf { it > 0 }?.let { "${it / 1_000} kbps" },
                    ).joinToString(" · "),
                    artwork = artwork,
                )
            },
            durationMs = sumOf(Song::durationMs),
            hasPage = albumId != null && key.isNotEmpty(),
        ),
    )
}

private val UNKNOWN_TAGS = setOf("<unknown>", "unknown album")
private val AlbumOrder: Comparator<Song> = compareBy<Song> { it.discNumber }
    .thenBy { it.trackNumber.takeIf { number -> number > 0 } ?: Int.MAX_VALUE }
    .thenBy { it.title.lowercase(Locale.ROOT) }
