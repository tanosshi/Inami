package com.tanos.inami.feature.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryHandoffViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playerController: PlayerController,
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    fun recordPlaylistOpened(playlistId: Long) {
        viewModelScope.launch { playlistRepository.recordPlaylistOpened(playlistId) }
    }

    /** [filtered] gives the songs a filter leaves on screen, or null to play from the whole library. */
    fun playSong(songId: Long, filtered: suspend () -> List<Song>? = { null }) {
        viewModelScope.launch {
            val songs = filtered() ?: musicRepository.observeSongs(SortOrder.TITLE_ASC).first()
            playFrom(songs, songs.indexOfFirst { it.id == songId })
        }
    }

    fun toggleSong(songId: Long) {
        val playback = playerController.state.value
        if (playback.currentSong?.id != songId) {
            playSong(songId)
        } else if (playback.isPlaying) {
            playerController.pause()
        } else {
            playerController.play()
        }
    }

    fun playAlbum(albumId: Long) {
        viewModelScope.launch { playFrom(musicRepository.observeAlbumTracks(albumId).first(), 0) }
    }

    fun shuffleAlbum(albumId: Long) {
        viewModelScope.launch {
            playFrom(musicRepository.observeAlbumTracks(albumId).first().shuffled(), 0)
            playerController.setShuffleEnabled(true)
        }
    }

    fun playArtist(artistId: Long) {
        viewModelScope.launch { playFrom(musicRepository.observeArtistTracks(artistId).first(), 0) }
    }

    fun playGenre(genreId: Long) {
        viewModelScope.launch { playFrom(musicRepository.observeGenreTracks(genreId).first(), 0) }
    }

    fun shuffleGenre(genreId: Long) {
        viewModelScope.launch {
            playFrom(musicRepository.observeGenreTracks(genreId).first().shuffled(), 0)
            playerController.setShuffleEnabled(true)
        }
    }

    /** Queues ONLY the playlist's tracks, starting at [songId] (or the first track). */
    fun playPlaylist(tracks: List<Song>, songId: Long? = null) {
        val start = songId?.let { id -> tracks.indexOfFirst { it.id == id } } ?: 0
        playFrom(tracks, start)
    }

    /** Shuffles within the playlist — the queue never leaves its tracks. */
    fun shufflePlaylist(tracks: List<Song>) {
        if (tracks.isEmpty()) return
        playFrom(tracks.shuffled(), 0)
        playerController.setShuffleEnabled(true)
    }

    fun shuffleAll(filtered: suspend () -> List<Song>? = { null }) {
        viewModelScope.launch {
            val songs = (filtered() ?: musicRepository.observeSongs(SortOrder.TITLE_ASC).first()).shuffled()
            playFrom(songs, 0)
            playerController.setShuffleEnabled(true)
        }
    }

    fun playAll() {
        viewModelScope.launch {
            playFrom(musicRepository.observeSongs(SortOrder.TITLE_ASC).first(), 0)
        }
    }

    private fun playFrom(songs: List<Song>, startIndex: Int) {
        if (songs.isEmpty()) return
        val specs = songs.map { it.toSpec() }
        playerController.setQueue(specs, startIndex = startIndex.coerceAtLeast(0))
        playerController.play()
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )
}
